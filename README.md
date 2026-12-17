# StudentApp

Application Android (Kotlin) de gestion scolaire avec trois espaces :

- **Étudiant** : accueil, emploi du temps, notes, absences, cours (PDF), tâches, notifications, profil.
- **Professeur** : tableau de bord, matières, supports de cours, appel (présent / absent / retard), profil.
- **Administrateur** : statistiques, gestion des professeurs, des étudiants et des matières.

Backend : [Supabase](https://supabase.com) (authentification, base Postgres, stockage des PDF, Edge Function).

## Installation

1. Cloner le dépôt et l'ouvrir dans Android Studio.
2. Copier `local.properties.example` en `local.properties` et renseigner `SUPABASE_URL` et `SUPABASE_KEY`
   (clé **publishable / anon** uniquement, jamais la clé `service_role`).
3. Préparer Supabase : voir [`supabase/README.md`](supabase/README.md)
   (scripts `01_admin_setup.sql`, `02_subjects_setup.sql` et l'Edge Function `admin-users`).
4. Lancer la configuration **app** avec ▶ Run.

## Sécurité

- Aucune clé n'est dans le code : elles sont lues depuis `local.properties` (non versionné) via `BuildConfig`.
- La création / suppression de comptes passe par une Edge Function côté serveur ; la clé `service_role` ne quitte jamais Supabase.
- Les règles RLS limitent chaque rôle à ses propres données.
