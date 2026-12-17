-- =====================================================================
--  StudentApp — Matières (à exécuter APRÈS 01_admin_setup.sql)
-- =====================================================================
--  Idempotent : peut être relancé sans perte de données.
--
--  • complète la table subjects (code, niveau, semestre, coefficient)
--  • fonctions admin : lister / créer-modifier / assigner / supprimer
--  • fonction prof   : ses matières avec nombre de supports
--  • appel (attendance) : un seul relevé par étudiant / matière / jour
-- =====================================================================


-- ---------------------------------------------------------------------
-- 1. TABLE SUBJECTS
-- ---------------------------------------------------------------------
create table if not exists public.subjects (
    id          uuid primary key default gen_random_uuid(),
    name        text not null,
    description text,
    teacher_id  uuid references public.profiles (id) on delete set null,
    created_at  timestamptz not null default now()
);

alter table public.subjects add column if not exists code        text;
alter table public.subjects add column if not exists level       text;
alter table public.subjects add column if not exists semester    int  default 1;
alter table public.subjects add column if not exists coefficient numeric default 1;

create index if not exists subjects_teacher_idx on public.subjects (teacher_id);

alter table public.subjects enable row level security;

-- Lecture pour tous les connectés (étudiants : catalogue des matières)
drop policy if exists "subjects_read_all" on public.subjects;
create policy "subjects_read_all" on public.subjects
    for select to authenticated using (true);

-- Le prof gère ses propres matières
drop policy if exists "subjects_teacher_write" on public.subjects;
create policy "subjects_teacher_write" on public.subjects
    for all to authenticated
    using (teacher_id = auth.uid() and public.is_teacher())
    with check (teacher_id = auth.uid() and public.is_teacher());

-- L'admin gère tout
drop policy if exists "admin_all_subjects" on public.subjects;
create policy "admin_all_subjects" on public.subjects
    for all to authenticated
    using (public.is_admin()) with check (public.is_admin());


-- ---------------------------------------------------------------------
-- 2. APPEL : un relevé par étudiant / matière / jour
-- ---------------------------------------------------------------------
do $$
begin
    if to_regclass('public.attendance') is not null then
        -- Supprime d'éventuels doublons avant de créer l'index unique
        delete from public.attendance a
        using public.attendance b
        where a.ctid < b.ctid
          and a.student_id = b.student_id
          and a.subject_id = b.subject_id
          and a.attendance_date = b.attendance_date;

        create unique index if not exists attendance_unique_day
            on public.attendance (student_id, subject_id, attendance_date);
    end if;
end $$;


-- ---------------------------------------------------------------------
-- 3. FONCTIONS ADMIN
-- ---------------------------------------------------------------------

-- 3.1 Liste des matières avec professeur et nombre de supports
create or replace function public.admin_list_subjects(p_search text default null)
returns table (
    id             uuid,
    name           text,
    description    text,
    code           text,
    level          text,
    semester       int,
    coefficient    numeric,
    teacher_id     uuid,
    teacher_name   text,
    supports_count bigint,
    created_at     timestamptz
)
language plpgsql
stable
security definer
set search_path = public
as $$
#variable_conflict use_column
begin
    if not public.is_admin() then
        raise exception 'Accès réservé aux administrateurs' using errcode = '42501';
    end if;

    return query
    select s.id, s.name, s.description, s.code, s.level, s.semester, s.coefficient,
           s.teacher_id,
           coalesce(p.display_name, p.email),
           (select count(*) from supports sp where sp.subject_id = s.id),
           s.created_at
    from   subjects s
    left join profiles p on p.id = s.teacher_id
    where  p_search is null or p_search = ''
       or  s.name ilike '%' || p_search || '%'
       or  coalesce(s.code, '') ilike '%' || p_search || '%'
       or  coalesce(p.display_name, '') ilike '%' || p_search || '%'
    order by s.name;
end;
$$;

-- 3.2 Créer (p_id null) ou modifier une matière
create or replace function public.admin_save_subject(
    p_id          uuid    default null,
    p_name        text    default null,
    p_description text    default null,
    p_code        text    default null,
    p_level       text    default null,
    p_semester    int     default 1,
    p_coefficient numeric default 1,
    p_teacher_id  uuid    default null)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
    v_id uuid;
begin
    if not public.is_admin() then
        raise exception 'Accès réservé aux administrateurs' using errcode = '42501';
    end if;
    if coalesce(trim(p_name), '') = '' then
        raise exception 'Le nom de la matière est obligatoire';
    end if;
    if p_teacher_id is not null and not exists (
        select 1 from profiles where id = p_teacher_id and role = 'teacher'
    ) then
        raise exception 'Le professeur choisi est introuvable';
    end if;
    if exists (
        select 1 from subjects
        where lower(name) = lower(trim(p_name))
          and coalesce(level, '') = coalesce(nullif(trim(p_level), ''), '')
          and (p_id is null or id <> p_id)
    ) then
        raise exception 'Une matière « % » existe déjà pour ce niveau', trim(p_name);
    end if;

    if p_id is null then
        insert into subjects (name, description, code, level, semester, coefficient, teacher_id)
        values (trim(p_name), nullif(trim(p_description), ''), nullif(trim(p_code), ''),
                nullif(trim(p_level), ''), coalesce(p_semester, 1), coalesce(p_coefficient, 1),
                p_teacher_id)
        returning id into v_id;
        perform log_admin_action('create_subject', v_id, json_build_object('name', p_name)::jsonb);
    else
        update subjects
        set name        = trim(p_name),
            description = nullif(trim(p_description), ''),
            code        = nullif(trim(p_code), ''),
            level       = nullif(trim(p_level), ''),
            semester    = coalesce(p_semester, 1),
            coefficient = coalesce(p_coefficient, 1),
            teacher_id  = p_teacher_id
        where id = p_id
        returning id into v_id;
        if v_id is null then
            raise exception 'Matière introuvable';
        end if;
        perform log_admin_action('update_subject', v_id, json_build_object('name', p_name)::jsonb);
    end if;

    return v_id;
end;
$$;

-- 3.3 Assigner (ou retirer, p_teacher_id null) un professeur
create or replace function public.admin_assign_subject(p_subject_id uuid, p_teacher_id uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    if not public.is_admin() then
        raise exception 'Accès réservé aux administrateurs' using errcode = '42501';
    end if;
    if p_teacher_id is not null and not exists (
        select 1 from profiles where id = p_teacher_id and role = 'teacher'
    ) then
        raise exception 'Le professeur choisi est introuvable';
    end if;

    update subjects set teacher_id = p_teacher_id where id = p_subject_id;
    perform log_admin_action('assign_subject', p_subject_id,
        json_build_object('teacher_id', p_teacher_id)::jsonb);
end;
$$;

-- 3.4 Supprimer une matière (refusé si des supports y sont liés)
create or replace function public.admin_delete_subject(p_subject_id uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_supports bigint;
begin
    if not public.is_admin() then
        raise exception 'Accès réservé aux administrateurs' using errcode = '42501';
    end if;

    select count(*) into v_supports from supports where subject_id = p_subject_id;
    if v_supports > 0 then
        raise exception 'Cette matière contient % support(s). Supprimez-les ou déplacez-les d''abord.', v_supports;
    end if;

    if to_regclass('public.attendance') is not null then
        execute 'delete from public.attendance where subject_id = $1' using p_subject_id;
    end if;

    delete from subjects where id = p_subject_id;
    perform log_admin_action('delete_subject', p_subject_id, '{}'::jsonb);
end;
$$;


-- ---------------------------------------------------------------------
-- 4. FONCTION PROFESSEUR
-- ---------------------------------------------------------------------
create or replace function public.teacher_my_subjects()
returns table (
    id             uuid,
    name           text,
    description    text,
    code           text,
    level          text,
    semester       int,
    coefficient    numeric,
    supports_count bigint,
    sessions_count bigint
)
language plpgsql
stable
security definer
set search_path = public
as $$
#variable_conflict use_column
begin
    if not (public.is_teacher() or public.is_admin()) then
        raise exception 'Accès réservé aux professeurs' using errcode = '42501';
    end if;

    return query
    select s.id, s.name, s.description, s.code, s.level, s.semester, s.coefficient,
           (select count(*) from supports sp where sp.subject_id = s.id),
           (select count(distinct a.attendance_date) from attendance a where a.subject_id = s.id)
    from   subjects s
    where  s.teacher_id = auth.uid()
    order by s.name;
end;
$$;


-- ---------------------------------------------------------------------
-- 5. DROITS
-- ---------------------------------------------------------------------
revoke execute on function public.admin_list_subjects(text) from public, anon;
revoke execute on function public.admin_save_subject(uuid, text, text, text, text, int, numeric, uuid) from public, anon;
revoke execute on function public.admin_assign_subject(uuid, uuid) from public, anon;
revoke execute on function public.admin_delete_subject(uuid) from public, anon;
revoke execute on function public.teacher_my_subjects() from public, anon;

grant execute on function public.admin_list_subjects(text) to authenticated;
grant execute on function public.admin_save_subject(uuid, text, text, text, text, int, numeric, uuid) to authenticated;
grant execute on function public.admin_assign_subject(uuid, uuid) to authenticated;
grant execute on function public.admin_delete_subject(uuid) to authenticated;
grant execute on function public.teacher_my_subjects() to authenticated;

notify pgrst, 'reload schema';
