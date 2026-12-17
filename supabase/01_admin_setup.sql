-- =====================================================================
--  StudentApp — Administration (à exécuter dans Supabase > SQL Editor)
-- =====================================================================
--  Ce script est IDEMPOTENT : il peut être relancé sans perte de données.
--  Il ne supprime aucune table ni aucune donnée existante.
--
--  Il met en place :
--    1. la table profiles complète (colonnes manquantes ajoutées)
--    2. la création automatique du profil à l'inscription
--    3. la fonction is_admin() et la protection des rôles
--    4. les règles de sécurité (RLS) pour admin / professeur / étudiant
--    5. un journal des actions admin
--    6. les fonctions RPC utilisées par l'écran administrateur
--    7. la désignation du premier administrateur (à la fin, à compléter)
-- =====================================================================


-- ---------------------------------------------------------------------
-- 1. TABLE PROFILES
-- ---------------------------------------------------------------------
create table if not exists public.profiles (
    id           uuid primary key references auth.users (id) on delete cascade,
    role         text        not null default 'student',
    is_active    boolean     not null default true,
    created_at   timestamptz not null default now()
);

alter table public.profiles add column if not exists email        text;
alter table public.profiles add column if not exists display_name text;
alter table public.profiles add column if not exists phone        text;
alter table public.profiles add column if not exists specialty    text;
alter table public.profiles add column if not exists department   text;
alter table public.profiles add column if not exists bio          text;
alter table public.profiles add column if not exists updated_at   timestamptz default now();

-- Rôles autorisés
do $$
begin
    if not exists (
        select 1 from pg_constraint
        where conname = 'profiles_role_check'
          and conrelid = 'public.profiles'::regclass
    ) then
        alter table public.profiles
            add constraint profiles_role_check
            check (role in ('student', 'teacher', 'admin'));
    end if;
end $$;

create index if not exists profiles_role_idx on public.profiles (role);

-- Recopie les e-mails déjà présents dans auth.users
update public.profiles p
set    email = u.email
from   auth.users u
where  u.id = p.id
  and  (p.email is null or p.email <> u.email);


-- ---------------------------------------------------------------------
-- 2. PROFIL CRÉÉ AUTOMATIQUEMENT À L'INSCRIPTION
-- ---------------------------------------------------------------------
--  Le rôle est lu dans raw_APP_meta_data (que seul le serveur peut écrire),
--  jamais dans user_meta_data : un étudiant ne peut donc pas s'inscrire
--  lui-même comme professeur ou admin.
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
    v_role text := coalesce(new.raw_app_meta_data ->> 'role', 'student');
begin
    if v_role not in ('student', 'teacher', 'admin') then
        v_role := 'student';
    end if;

    insert into public.profiles (id, email, display_name, role, is_active)
    values (
        new.id,
        new.email,
        coalesce(new.raw_user_meta_data ->> 'full_name',
                 new.raw_user_meta_data ->> 'display_name',
                 split_part(new.email, '@', 1)),
        v_role,
        true
    )
    on conflict (id) do update
        set email = excluded.email;

    return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
    after insert on auth.users
    for each row execute function public.handle_new_user();


-- ---------------------------------------------------------------------
-- 3. FONCTIONS DE RÔLE + PROTECTION
-- ---------------------------------------------------------------------
create or replace function public.current_role_name()
returns text
language sql
stable
security definer
set search_path = public
as $$
    select role from public.profiles where id = auth.uid();
$$;

create or replace function public.is_admin()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1 from public.profiles
        where id = auth.uid() and role = 'admin' and is_active
    );
$$;

create or replace function public.is_teacher()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1 from public.profiles
        where id = auth.uid() and role = 'teacher' and is_active
    );
$$;

-- Empêche un non-admin de modifier son propre rôle ou son statut actif
create or replace function public.protect_profile_fields()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    -- auth.uid() est NULL pour le service_role / SQL Editor : autorisé
    if auth.uid() is not null and not public.is_admin() then
        new.role      := old.role;
        new.is_active := old.is_active;
        new.email     := old.email;
    end if;
    new.updated_at := now();
    return new;
end;
$$;

drop trigger if exists protect_profile_fields on public.profiles;
create trigger protect_profile_fields
    before update on public.profiles
    for each row execute function public.protect_profile_fields();


-- ---------------------------------------------------------------------
-- 4. SÉCURITÉ (RLS) — PROFILES
-- ---------------------------------------------------------------------
alter table public.profiles enable row level security;

drop policy if exists "profiles_select_self_staff" on public.profiles;
create policy "profiles_select_self_staff" on public.profiles
    for select to authenticated
    using (
        id = auth.uid()
        or public.is_admin()
        or public.is_teacher()                 -- les profs voient la liste des étudiants
        or role = 'teacher'                    -- tout le monde voit les profs
    );

drop policy if exists "profiles_update_self_or_admin" on public.profiles;
create policy "profiles_update_self_or_admin" on public.profiles
    for update to authenticated
    using (id = auth.uid() or public.is_admin())
    with check (id = auth.uid() or public.is_admin());

drop policy if exists "profiles_insert_admin" on public.profiles;
create policy "profiles_insert_admin" on public.profiles
    for insert to authenticated
    -- Un utilisateur peut créer SON profil, uniquement en tant qu'étudiant
    with check (public.is_admin() or (id = auth.uid() and role = 'student'));

drop policy if exists "profiles_delete_admin" on public.profiles;
create policy "profiles_delete_admin" on public.profiles
    for delete to authenticated
    using (public.is_admin());


-- ---------------------------------------------------------------------
-- 4b. SÉCURITÉ — ACCÈS COMPLET ADMIN AUX AUTRES TABLES
-- ---------------------------------------------------------------------
--  Ajoute une règle « l'admin peut tout faire » sur chaque table existante.
--  Les règles déjà en place pour profs / étudiants ne sont pas modifiées.
do $$
declare
    t text;
begin
    foreach t in array array['subjects', 'supports', 'attendance',
                             'exercises', 'absences', 'grades']
    loop
        if to_regclass('public.' || t) is not null then
            execute format('alter table public.%I enable row level security', t);
            execute format('drop policy if exists "admin_all_%s" on public.%I', t, t);
            execute format(
                'create policy "admin_all_%s" on public.%I for all to authenticated '
                || 'using (public.is_admin()) with check (public.is_admin())', t, t);
        end if;
    end loop;
end $$;

--  ATTENTION : activer la RLS sur une table qui n'avait AUCUNE règle bloque
--  les profs et étudiants sur cette table. Les règles ci-dessous rétablissent
--  l'usage normal de l'app (créées seulement si la table existe).
do $$
begin
    -- subjects : lecture pour tous les connectés, écriture par le prof concerné
    if to_regclass('public.subjects') is not null then
        drop policy if exists "subjects_read_all" on public.subjects;
        create policy "subjects_read_all" on public.subjects
            for select to authenticated using (true);
        drop policy if exists "subjects_teacher_write" on public.subjects;
        create policy "subjects_teacher_write" on public.subjects
            for all to authenticated
            using (teacher_id = auth.uid()) with check (teacher_id = auth.uid());
    end if;

    -- supports : étudiants lisent les publiés, prof gère les siens
    if to_regclass('public.supports') is not null then
        drop policy if exists "supports_read_published" on public.supports;
        create policy "supports_read_published" on public.supports
            for select to authenticated
            using (is_published or teacher_id = auth.uid());
        drop policy if exists "supports_teacher_write" on public.supports;
        create policy "supports_teacher_write" on public.supports
            for all to authenticated
            using (teacher_id = auth.uid()) with check (teacher_id = auth.uid());
    end if;

    -- attendance : prof gère ses relevés, étudiant lit les siens
    if to_regclass('public.attendance') is not null then
        drop policy if exists "attendance_teacher_write" on public.attendance;
        create policy "attendance_teacher_write" on public.attendance
            for all to authenticated
            using (teacher_id = auth.uid()) with check (teacher_id = auth.uid());
        drop policy if exists "attendance_student_read" on public.attendance;
        create policy "attendance_student_read" on public.attendance
            for select to authenticated using (student_id = auth.uid());
    end if;

    -- exercises / absences / grades : le prof gère ses lignes
    if to_regclass('public.exercises') is not null then
        drop policy if exists "exercises_teacher_all" on public.exercises;
        create policy "exercises_teacher_all" on public.exercises
            for all to authenticated
            using (teacher_id = auth.uid()) with check (teacher_id = auth.uid());
    end if;
    if to_regclass('public.absences') is not null then
        drop policy if exists "absences_teacher_all" on public.absences;
        create policy "absences_teacher_all" on public.absences
            for all to authenticated
            using (teacher_id = auth.uid()) with check (teacher_id = auth.uid());
    end if;
    if to_regclass('public.grades') is not null then
        drop policy if exists "grades_teacher_all" on public.grades;
        create policy "grades_teacher_all" on public.grades
            for all to authenticated
            using (teacher_id = auth.uid()) with check (teacher_id = auth.uid());
    end if;
end $$;


-- ---------------------------------------------------------------------
-- 5. JOURNAL DES ACTIONS ADMIN
-- ---------------------------------------------------------------------
create table if not exists public.admin_audit_log (
    id          bigint generated always as identity primary key,
    admin_id    uuid,
    action      text        not null,
    target_id   uuid,
    details     jsonb       default '{}'::jsonb,
    created_at  timestamptz not null default now()
);

alter table public.admin_audit_log enable row level security;

drop policy if exists "audit_admin_read" on public.admin_audit_log;
create policy "audit_admin_read" on public.admin_audit_log
    for select to authenticated using (public.is_admin());

create or replace function public.log_admin_action(
    p_action text, p_target uuid, p_details jsonb default '{}'::jsonb)
returns void
language sql
security definer
set search_path = public
as $$
    insert into public.admin_audit_log (admin_id, action, target_id, details)
    values (auth.uid(), p_action, p_target, coalesce(p_details, '{}'::jsonb));
$$;
revoke execute on function public.log_admin_action(text, uuid, jsonb) from public, anon;


-- ---------------------------------------------------------------------
-- 6. FONCTIONS RPC DE L'ÉCRAN ADMINISTRATEUR
-- ---------------------------------------------------------------------

-- 6.1 Statistiques globales
create or replace function public.admin_stats()
returns json
language plpgsql
stable
security definer
set search_path = public
as $$
declare
    v_subjects bigint := 0;
    v_supports bigint := 0;
begin
    if not public.is_admin() then
        raise exception 'Accès réservé aux administrateurs' using errcode = '42501';
    end if;

    -- Requêtes dynamiques : ne plantent pas si la table n'existe pas encore
    if to_regclass('public.subjects') is not null then
        execute 'select count(*) from public.subjects' into v_subjects;
    end if;
    if to_regclass('public.supports') is not null then
        execute 'select count(*) from public.supports' into v_supports;
    end if;

    return json_build_object(
        'students', (select count(*) from profiles where role = 'student'),
        'teachers', (select count(*) from profiles where role = 'teacher'),
        'admins',   (select count(*) from profiles where role = 'admin'),
        'inactive', (select count(*) from profiles where not is_active),
        'subjects', v_subjects,
        'supports', v_supports
    );
end;
$$;

-- 6.2 Liste des utilisateurs (filtre par rôle + recherche)
create or replace function public.admin_list_users(
    p_role   text default null,
    p_search text default null)
returns table (
    id           uuid,
    email        text,
    display_name text,
    role         text,
    is_active    boolean,
    department   text,
    specialty    text,
    phone        text,
    created_at   timestamptz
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
    select p.id,
           coalesce(p.email, u.email)::text,
           p.display_name,
           p.role,
           p.is_active,
           p.department,
           p.specialty,
           p.phone,
           p.created_at
    from   profiles p
    left join auth.users u on u.id = p.id
    where  (p_role is null or p.role = p_role)
      and  (p_search is null or p_search = ''
            or coalesce(p.display_name, '') ilike '%' || p_search || '%'
            or coalesce(p.email, u.email, '') ilike '%' || p_search || '%')
    order by p.created_at desc;
end;
$$;

-- 6.3 Activer / désactiver un compte
create or replace function public.admin_set_active(p_user_id uuid, p_active boolean)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    if not public.is_admin() then
        raise exception 'Accès réservé aux administrateurs' using errcode = '42501';
    end if;
    if p_user_id = auth.uid() and not p_active then
        raise exception 'Vous ne pouvez pas désactiver votre propre compte';
    end if;

    update profiles set is_active = p_active where id = p_user_id;
    perform log_admin_action(
        case when p_active then 'activate_user' else 'deactivate_user' end,
        p_user_id, '{}'::jsonb);
end;
$$;

-- 6.4 Changer le rôle (ex. promouvoir un étudiant en professeur)
create or replace function public.admin_set_role(p_user_id uuid, p_role text)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    if not public.is_admin() then
        raise exception 'Accès réservé aux administrateurs' using errcode = '42501';
    end if;
    if p_role not in ('student', 'teacher', 'admin') then
        raise exception 'Rôle invalide : %', p_role;
    end if;
    if p_user_id = auth.uid() and p_role <> 'admin' then
        raise exception 'Vous ne pouvez pas retirer votre propre rôle administrateur';
    end if;

    update profiles set role = p_role where id = p_user_id;
    perform log_admin_action('set_role', p_user_id, json_build_object('role', p_role)::jsonb);
end;
$$;

-- 6.5 Mettre à jour les informations d'un professeur
create or replace function public.admin_update_profile(
    p_user_id     uuid,
    p_display_name text default null,
    p_department   text default null,
    p_specialty    text default null,
    p_phone        text default null)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    if not public.is_admin() then
        raise exception 'Accès réservé aux administrateurs' using errcode = '42501';
    end if;

    update profiles
    set display_name = coalesce(nullif(p_display_name, ''), display_name),
        department   = coalesce(p_department, department),
        specialty    = coalesce(p_specialty, specialty),
        phone        = coalesce(p_phone, phone)
    where id = p_user_id;

    perform log_admin_action('update_profile', p_user_id, '{}'::jsonb);
end;
$$;

-- Droits d'exécution : uniquement les utilisateurs connectés
-- (chaque fonction vérifie ensuite is_admin()).
revoke execute on function public.admin_stats()                              from public, anon;
revoke execute on function public.admin_list_users(text, text)               from public, anon;
revoke execute on function public.admin_set_active(uuid, boolean)            from public, anon;
revoke execute on function public.admin_set_role(uuid, text)                 from public, anon;
revoke execute on function public.admin_update_profile(uuid, text, text, text, text) from public, anon;

grant execute on function public.admin_stats()                              to authenticated;
grant execute on function public.admin_list_users(text, text)               to authenticated;
grant execute on function public.admin_set_active(uuid, boolean)            to authenticated;
grant execute on function public.admin_set_role(uuid, text)                 to authenticated;
grant execute on function public.admin_update_profile(uuid, text, text, text, text) to authenticated;
grant execute on function public.is_admin()                                 to authenticated;
grant execute on function public.is_teacher()                               to authenticated;


-- Recharge immédiatement le cache de l'API (nouvelles fonctions visibles)
notify pgrst, 'reload schema';


-- ---------------------------------------------------------------------
-- 7. PREMIER ADMINISTRATEUR  (À COMPLÉTER PUIS EXÉCUTER UNE FOIS)
-- ---------------------------------------------------------------------
--  1) Créez le compte dans Authentication > Users > Add user
--     (ou inscrivez-vous depuis l'app).
--  2) Remplacez l'adresse ci-dessous puis exécutez ces deux lignes :
--
-- update public.profiles set role = 'admin', is_active = true
-- where email = 'admin@votre-ecole.com';
--
-- update auth.users set raw_app_meta_data = raw_app_meta_data || '{"role":"admin"}'
-- where email = 'admin@votre-ecole.com';
