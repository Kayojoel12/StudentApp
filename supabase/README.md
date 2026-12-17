# StudentApp — Mise en place Supabase (administration)

## 1. Script SQL
1. Ouvrir **Supabase > SQL Editor > New query**.
2. Coller le contenu de `01_admin_setup.sql` et cliquer **Run**.
   Le script peut être relancé sans risque : il ne supprime aucune donnée.
3. Désigner le premier administrateur : en bas du script, décommenter les
   deux requêtes `update`, mettre votre e-mail admin, puis **Run**.

## 2. Edge Function `admin-users`

> Déployée actuellement sous le nom **`bright-task`** (nom choisi par Supabase).
> L'app utilise ce nom (constante `ADMIN_FUNCTION` dans `AdminDashboardActivity.kt`).
Elle crée et supprime les comptes (la clé `service_role` reste sur le serveur).

Avec la CLI Supabase (https://supabase.com/docs/guides/cli) :

```powershell
supabase login
```

```powershell
supabase link --project-ref <VOTRE_PROJECT_REF>
```

```powershell
supabase functions deploy admin-users
```

Sans CLI : **Edge Functions > Deploy a new function > Via Editor**,
nommer la fonction `admin-users` et coller le contenu de
`functions/admin-users/index.ts`.

`SUPABASE_URL` et `SUPABASE_SERVICE_ROLE_KEY` sont fournis automatiquement
par Supabase : aucune clé à saisir.

## 3. Ce que l'admin peut faire dans l'app
| Action | Mécanisme |
|---|---|
| Voir les statistiques | RPC `admin_stats` |
| Lister / rechercher profs et étudiants | RPC `admin_list_users` |
| Ajouter un professeur | Edge Function `create_teacher` |
| Supprimer un compte | Edge Function `delete_user` |
| Nouveau mot de passe | Edge Function `reset_password` |
| Activer / désactiver un compte | RPC `admin_set_active` |
| Promouvoir étudiant → professeur (et inverse) | RPC `admin_set_role` |
| Modifier nom, département, spécialité, téléphone | RPC `admin_update_profile` |

Toutes les actions sont tracées dans la table `admin_audit_log`.

## Sécurité
- Le rôle n'est jamais pris dans les données d'inscription envoyées par
  l'utilisateur : un étudiant ne peut pas s'inscrire comme professeur.
- Un non-admin ne peut pas modifier son propre `role` ni `is_active`.
- Un admin ne peut ni se supprimer, ni se désactiver, ni se retirer le rôle admin.
