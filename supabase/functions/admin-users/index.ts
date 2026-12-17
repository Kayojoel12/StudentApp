// =====================================================================
//  Edge Function « admin-users » — StudentApp
// ---------------------------------------------------------------------
//  Crée / supprime des comptes (professeurs, étudiants) côté serveur.
//  La clé service_role reste sur le serveur Supabase : elle n'est JAMAIS
//  dans l'application Android.
//
//  Actions (corps JSON) :
//    { "action": "create_teacher", "email", "password", "display_name",
//      "department"?, "specialty"?, "phone"? }
//    { "action": "create_student", "email", "password", "display_name" }
//    { "action": "delete_user", "user_id" }
//    { "action": "reset_password", "user_id", "password" }
//
//  Seul un utilisateur connecté dont profiles.role = 'admin' (et actif)
//  peut appeler cette fonction.
// =====================================================================

import { createClient } from "npm:@supabase/supabase-js@2.45.4";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return json({ error: "Méthode non autorisée" }, 405);

  const url = Deno.env.get("SUPABASE_URL")!;
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const admin = createClient(url, serviceKey, {
    auth: { autoRefreshToken: false, persistSession: false },
  });

  // ---------- 1. Vérifier l'appelant ----------
  const token = (req.headers.get("Authorization") ?? "").replace(/^Bearer\s+/i, "");
  if (!token) return json({ error: "Non authentifié" }, 401);

  const { data: caller, error: callerError } = await admin.auth.getUser(token);
  if (callerError || !caller?.user) return json({ error: "Session invalide" }, 401);

  const { data: callerProfile } = await admin
    .from("profiles")
    .select("role, is_active")
    .eq("id", caller.user.id)
    .maybeSingle();

  if (!callerProfile || callerProfile.role !== "admin" || !callerProfile.is_active) {
    return json({ error: "Accès réservé aux administrateurs" }, 403);
  }

  // ---------- 2. Lire la requête ----------
  let body: Record<string, string | undefined>;
  try {
    body = await req.json();
  } catch {
    return json({ error: "Corps JSON invalide" }, 400);
  }

  const log = (action: string, target: string | null, details: unknown = {}) =>
    admin.from("admin_audit_log").insert({
      admin_id: caller.user.id,
      action,
      target_id: target,
      details,
    });

  try {
    switch (body.action) {
      // ---------- Création d'un compte ----------
      case "create_teacher":
      case "create_student": {
        const role = body.action === "create_teacher" ? "teacher" : "student";
        const email = (body.email ?? "").trim().toLowerCase();
        const password = body.password ?? "";
        const displayName = (body.display_name ?? "").trim();

        if (!EMAIL_RE.test(email)) return json({ error: "Adresse e-mail invalide" }, 400);
        if (password.length < 8) {
          return json({ error: "Le mot de passe doit contenir au moins 8 caractères" }, 400);
        }
        if (!displayName) return json({ error: "Le nom est obligatoire" }, 400);

        const { data: created, error } = await admin.auth.admin.createUser({
          email,
          password,
          email_confirm: true,
          app_metadata: { role },                 // lu par le trigger handle_new_user
          user_metadata: { full_name: displayName },
        });
        if (error) {
          const msg = /already|exists|registered/i.test(error.message)
            ? "Un compte existe déjà avec cette adresse e-mail"
            : error.message;
          return json({ error: msg }, 400);
        }

        const userId = created.user!.id;

        // Le trigger crée le profil ; on le complète (upsert = sûr même sans trigger)
        const { error: profileError } = await admin.from("profiles").upsert({
          id: userId,
          email,
          display_name: displayName,
          role,
          is_active: true,
          department: body.department ?? null,
          specialty: body.specialty ?? null,
          phone: body.phone ?? null,
        });
        if (profileError) {
          // Annule la création pour ne pas laisser un compte sans profil
          await admin.auth.admin.deleteUser(userId);
          return json({ error: "Profil non créé : " + profileError.message }, 500);
        }

        await log(`create_${role}`, userId, { email, display_name: displayName });
        return json({ ok: true, user_id: userId });
      }

      // ---------- Suppression d'un compte ----------
      case "delete_user": {
        const userId = body.user_id ?? "";
        if (!userId) return json({ error: "user_id manquant" }, 400);
        if (userId === caller.user.id) {
          return json({ error: "Vous ne pouvez pas supprimer votre propre compte" }, 400);
        }

        const { data: target } = await admin
          .from("profiles")
          .select("role, email, display_name")
          .eq("id", userId)
          .maybeSingle();

        if (target?.role === "admin") {
          return json({ error: "Un administrateur ne peut pas être supprimé ici" }, 400);
        }

        // Supprime d'abord le profil (si la clé étrangère n'est pas en cascade)
        const { error: profileError } = await admin.from("profiles").delete().eq("id", userId);
        if (profileError) {
          return json({
            error:
              "Suppression impossible : ce compte est encore lié à des cours ou des notes. " +
              "Désactivez-le plutôt. (" + profileError.message + ")",
          }, 409);
        }

        const { error } = await admin.auth.admin.deleteUser(userId);
        if (error) return json({ error: error.message }, 400);

        await log("delete_user", userId, { email: target?.email, role: target?.role });
        return json({ ok: true });
      }

      // ---------- Nouveau mot de passe ----------
      case "reset_password": {
        const userId = body.user_id ?? "";
        const password = body.password ?? "";
        if (!userId) return json({ error: "user_id manquant" }, 400);
        if (password.length < 8) {
          return json({ error: "Le mot de passe doit contenir au moins 8 caractères" }, 400);
        }
        const { error } = await admin.auth.admin.updateUserById(userId, { password });
        if (error) return json({ error: error.message }, 400);

        await log("reset_password", userId);
        return json({ ok: true });
      }

      default:
        return json({ error: "Action inconnue" }, 400);
    }
  } catch (e) {
    return json({ error: e instanceof Error ? e.message : String(e) }, 500);
  }
});
