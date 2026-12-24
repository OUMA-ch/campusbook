# CampusBook

Projet DevOps : application de réservation de salles pour un campus.

## Communication
- Répondre en darija marocaine en lettres latines, avec les termes techniques en français.
- Le code (classes, méthodes, variables, messages d'erreur) est écrit en anglais.
- Expliquer simplement le pourquoi de chaque choix.

## Contexte technique
- Java 21, Spring Boot 4.2.1, Maven Wrapper (`.\mvnw.cmd`), PostgreSQL 17 dans Docker (`compose.yaml`), Flyway, JPA.
- Package de base : `com.campusbook`.
- Windows PowerShell 5.1.
- La base écoute sur le port **5433**.
- Le port 8080 est pris : lancer l'app avec `$env:SERVER_PORT = "8081"`.
- `spring.jpa.hibernate.ddl-auto=validate` et `spring.jpa.open-in-view=false` : garder ces réglages.

## Règles à respecter
- Les migrations Flyway déjà appliquées (V1, V2, ...) ne sont **jamais** modifiées. Tout changement de table passe par une nouvelle migration.
- Git : le dépôt a sa propre identité locale (OUMA-ch). Ne pas toucher à la configuration Git (ni locale, ni globale).
- Ne jamais supprimer le volume Docker de la base (pas de `docker compose down -v`).
- Les données de test créées à la main ont un nom qui commence par `TEST`, et seules celles-là sont supprimées après.
- Pas de Lombok. Aucune dépendance ajoutée sans demander.
- Ne jamais désactiver un test : corriger la cause.
- Arrêter seulement l'application qu'on a lancée soi-même.

## Conception validée
- Rôles : ADMIN, PROF, ETUDIANT. Seul l'admin crée les comptes et gère les salles et les équipements.
- Statuts d'une réservation : EN_ATTENTE, CONFIRMEE, REFUSEE, ANNULEE.
  - L'étudiant attend la validation de l'admin ; le prof et l'admin sont confirmés directement.
  - EN_ATTENTE et CONFIRMEE bloquent la salle.
- Chevauchement : `start1 < end2 ET start2 < end1`. 10h-12h puis 12h-14h est accepté.
- Limites de l'étudiant : 2 heures par jour, et 14 jours à l'avance au maximum.
- Une réservation n'est jamais supprimée, elle change de statut. Une salle n'est jamais supprimée, elle est désactivée.
- Notifications dans l'app, sans email.
- Interface en Thymeleaf dans la même application. Les pages et l'API utilisent les mêmes Services.
- Codes HTTP : 400 données invalides, 401 sans login, 403 mauvais rôle, 404 introuvable, 409 conflit.

## Architecture du code
- Un package par domaine (`equipment`, `room`, `error`, ...), avec Controller, Service, Repository.
- Les règles métier sont dans le Service (comme ça l'API et les pages Thymeleaf partagent les mêmes règles).
- Records pour les requêtes et les réponses ; les entités JPA ne sortent pas dans l'API.
- Éviter le N+1 (`@EntityGraph` / fetch join pour charger les relations).
- Erreurs : exceptions de `com.campusbook.error` traduites en `ProblemDetail` par `GlobalExceptionHandler`.

## Sécurité (étape 2)
- Deux configurations dans `SecurityConfig` :
  - `/api/**` : HTTP Basic, sans session, CSRF désactivé seulement ici. 401 et 403 en `ProblemDetail`, jamais de redirection.
  - Le reste : login par formulaire (page par défaut jusqu'à l'étape 5), session, CSRF activé. Seul `/actuator/health` est public.
- Les droits sont vérifiés deux fois : par URL dans `SecurityConfig` (refus avant de lire le corps) et par `@PreAuthorize` / `@PostAuthorize` sur les Services (partagés avec les futures pages). Une nouvelle action réservée à un rôle doit avoir les deux.
- Une salle inactive (`includeInactive=true` ou `GET /api/rooms/{id}`) : ADMIN seulement, sinon 403.
- L'email sert d'identifiant. Il est enregistré en minuscules et ne change pas avec PUT.
- Mot de passe : BCrypt, 8 caractères au minimum, 72 octets au maximum. Jamais de mot de passe ni de hash dans une réponse, un log ou Git (`toString()` masqué dans les requêtes).
- Le dernier ADMIN ne peut pas perdre son rôle (409) ; les lignes ADMIN sont verrouillées pendant la vérification.
- Premier admin : créé au démarrage par `FirstAdminInitializer` avec `APP_ADMIN_NAME`, `APP_ADMIN_EMAIL`, `APP_ADMIN_PASSWORD`, seulement si aucun ADMIN n'existe. Variables absentes ou invalides : avertissement dans le log, l'app démarre quand même.
- Index uniques sur `lower(name)` et `lower(email)` (V3) : deux doublons simultanés donnent 409.
- `SecurityTest` remplace les repositories par des mocks : il ne touche pas aux comptes de la base.

## Étapes du projet
1. Salles et équipements — **fait**
2. Login et rôles — **fait**
3. Réservation, recherche et limites
4. Validation, historique, notifications
5. Interface web et planning du jour
6. Tests d'intégration et couverture 70 %
7. Docker, CI/CD, Terraform, AWS
8. Ansible

Avancer une étape à la fois, et attendre l'accord avant de commencer la suivante.

## Commandes utiles
```powershell
docker compose up -d --wait
.\mvnw.cmd test
$env:SERVER_PORT = "8081"; .\mvnw.cmd spring-boot:run
```
