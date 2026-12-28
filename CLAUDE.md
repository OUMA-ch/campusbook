# CampusBook

Projet DevOps : application de réservation de salles pour un campus.

## Communication
- Répondre en darija marocaine en lettres latines, avec les termes techniques en français.
- Le code (classes, méthodes, variables, commentaires, logs) est écrit en anglais.
- Tout ce que l'utilisateur voit est en français avec les accents : pages, messages d'erreur et de validation (aussi dans l'API), notifications. Dates `24/12/2026`, heures `10:00`.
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
  - Le reste : login par formulaire (`/login`, notre page), session, CSRF activé. Sont publics : `/login`, `/actuator/health`, et les fichiers `/css/**`, `/js/**`, `/icon.svg`. Un en-tête CSP refuse tout script ou style qui ne vient pas de nous (donc pas de `style=` ni de `<script>` dans les pages).
- Les droits sont vérifiés deux fois : par URL dans `SecurityConfig` (refus avant de lire le corps) et par `@PreAuthorize` / `@PostAuthorize` sur les Services (partagés avec les pages). Une nouvelle action réservée à un rôle doit avoir les deux.
- Une salle inactive (`includeInactive=true` ou `GET /api/rooms/{id}`) : ADMIN seulement, sinon 403.
- L'email sert d'identifiant. Il est enregistré en minuscules et ne change pas avec PUT.
- Mot de passe : BCrypt, 8 caractères au minimum, 72 octets au maximum. Jamais de mot de passe ni de hash dans une réponse, un log ou Git (`toString()` masqué dans les requêtes).
- Le dernier ADMIN ne peut pas perdre son rôle (409) ; les lignes ADMIN sont verrouillées pendant la vérification.
- Premier admin : créé au démarrage par `FirstAdminInitializer` avec `APP_ADMIN_NAME`, `APP_ADMIN_EMAIL`, `APP_ADMIN_PASSWORD`, seulement si aucun ADMIN n'existe. Variables absentes ou invalides : avertissement dans le log, l'app démarre quand même.
- Index uniques sur `lower(name)` et `lower(email)` (V3) : deux doublons simultanés donnent 409.
- `SecurityIT` remplace les repositories par des mocks : il ne touche pas aux comptes de la base.

## Réservation et recherche (étape 3)
- Package `booking` : il dépend de `room` et `user`, jamais l'inverse. La recherche `GET /api/rooms/available` est donc aussi dans `booking` (`AvailabilityController`, `AvailabilityService`).
- Heure : bean `Clock` (`ClockConfig`), fuseau `campusbook.time-zone` (Africa/Casablanca). Jamais `LocalDateTime.now()` ou `LocalDate.now()` sans ce `Clock`. Les tests utilisent une heure fixe.
- Dates de l'API : heure locale du campus, format `2030-03-05T10:00` (secondes optionnelles). Un fuseau (`Z`, `+01:00`) est refusé (400) au lieu d'être ignoré.
- `TimeSlotValidator` contient les règles de date, partagées par la réservation et la recherche. Une réservation reste dans la même journée (fin à minuit = 400).
- Limites de l'étudiant : `campusbook.booking.student-max-advance-days` et `campusbook.booking.student-max-per-day`. La limite de 14 jours s'applique aussi à la recherche d'un étudiant (400).
- L'utilisateur vient du login, jamais du corps de la requête.
- `BookingService.create` verrouille l'utilisateur, puis la salle (`SELECT ... FOR UPDATE`), toujours dans cet ordre pour éviter un deadlock. Tout nouveau code qui verrouille les deux garde cet ordre.
- Chevauchement vérifié dans le Service (`TimeSlot.overlaps`) et par la contrainte `bookings_no_overlap` (dernière protection, traduite en 409). `BookingStatus.BLOCKING` doit rester identique à la liste de la contrainte.
- Un équipement inconnu dans la recherche donne une liste vide, pas une erreur.
- Aucune migration n'a été nécessaire : V2 contient déjà les colonnes et la contrainte.
- `BookingRepositoryIT` utilise un vrai PostgreSQL, avec rollback après chaque test.

## Validation, historique et notifications (étape 4)
- Toutes les transitions sont dans l'entité `Booking` (`approve`, `reject`, `cancel`). Il n'y a pas de setter pour le statut : ne pas en ajouter.
  - Accepter : avant le début seulement. Refuser : possible même après le début, pour fermer une vieille demande.
  - Annuler : le propriétaire avant le début, l'admin avant la fin (aussi pour ses propres réservations). `decided_by` garde seulement l'admin qui accepte ou refuse, pas celui qui annule.
- Actions simultanées : `BookingService.lockBooking` lit le statut, verrouille la ligne, puis compare. Si le statut a changé pendant l'attente : 409. Le verrou seul ne suffit pas, car une réservation juste acceptée peut encore être annulée.
- Le droit d'annuler dépend du propriétaire : il est vérifié dans `BookingService` seulement (403), l'URL demande juste un login.
- Listes paginées : `PageQuery` (20 par défaut, 100 au maximum, sinon 400) et `PageResponse`, dans le package `page`. La plus récente d'abord = tri par `id` décroissant (ordre de création, pas la date du créneau).
- Package `notification` : il ne dépend pas de `booking` (il garde seulement `bookingId`). `BookingNotifier` (dans `booking`) choisit les destinataires et écrit les messages, en français.
- `NotificationService.send` est en `Propagation.MANDATORY` : impossible de l'appeler sans la transaction de l'action.
- `Notification` coupe le message à 255 caractères avec `…`. La date et la salle sont au début ; la raison complète reste dans `rejectionReason`.
- La notification d'un autre utilisateur donne 404, pas 403.
- Aucune migration n'a été nécessaire : V2 contient déjà `decided_by`, `rejection_reason` et `notifications`.
- `BookingTransactionIT` et `BookingJourneyIT` font de vrais commits, puis suppriment leurs lignes `TEST`. Ne pas lancer les classes `...IT` en parallèle : elles partagent le même conteneur.

## Pages web des utilisateurs (étape 5, partie A)
- Package `web` : les contrôleurs de pages (`@Controller`). Ils appellent seulement les Services, jamais les Repository. Les formulaires restent en texte (`FormValues` les lit), pour réafficher une valeur fausse.
- Pages : `/login`, `/` (planning), `/salles`, `/reserver`, `/mes-reservations`, `/mes-reservations/{id}/annuler`, `/notifications`.
- Templates : `layout.html` (en-tête et menu), `fragments.html` (messages, statut, pagination). Toujours `th:text`, jamais `th:utext`. Formulaires avec `th:action` (ajoute le jeton CSRF), puis redirection après un succès.
- Tout marche sans JavaScript : l'annulation se confirme sur une vraie page. `app.js` met seulement à jour le créneau rappelé.
- `PlanningService` sert la page d'accueil et `GET /api/planning?date=`. `PlanningResponse` ne contient jamais le nom, l'email ni le motif : ne pas en ajouter. Une case est cliquable selon `TimeSlotValidator.isBookable` (mêmes règles que la réservation). Une heure libre déjà commencée affiche « Passé » (`Cell.past`).
- `Booking.isCancellable` est la règle de `cancel` : elle décide aussi si le bouton Annuler est affiché. La réservation d'un autre donne 404 sur la page de confirmation.
- Erreurs : `GlobalExceptionHandler` seulement pour les `@RestController`, `PageExceptionHandler` pour `web`. Le reste passe par `ErrorPageController` (`/error`) : `ProblemDetail` pour `/api/**`, page HTML sinon. Textes dans `ErrorText`, sans détail technique.
- Profil `demo` (`DemoDataInitializer`), jamais actif par défaut, avec `APP_DEMO_PASSWORD`. Comptes : `admin@`, `prof@` et `etudiant@demo.campusbook.test`.
  - À chaque démarrage, ces 3 comptes (emails exacts, s'ils existent) reçoivent le mot de passe de `APP_DEMO_PASSWORD`. Aucun autre compte ni aucune autre donnée ne change. Mot de passe oublié : changer la variable, puis redémarrer.
  - Les données sont créées seulement si aucune salle n'existe (même inactive). Une seule transaction : tout est créé, ou rien.
- Dépendances ajoutées : `spring-boot-starter-thymeleaf` et `thymeleaf-extras-springsecurity6`.
- Aucune migration n'a été nécessaire.

## Pages web de l'admin (étape 5, partie B)
- Adresses : `/admin/demandes`, `/admin/salles`, `/admin/equipements`, `/admin/utilisateurs`, `/admin/historique` (`/admin` mène aux demandes). Contrôleurs `Admin...PageController` dans `web`, templates dans `templates/admin`.
- `/admin/**` demande le rôle ADMIN dans `SecurityConfig`, et chaque méthode du Service a son `@PreAuthorize`. Le menu caché ne protège rien : il simplifie seulement la page.
- `AdminBooking` dit quelles actions marcheraient maintenant (`Booking.isApprovable`, `Booking.isCancellable`) : les pages ne recalculent jamais ces règles.
- Demandes : le créneau le plus proche d'abord ; ceux qui ont déjà commencé sont à la fin et peuvent seulement être refusés.
- Conflit avec un autre admin (409) : la même page est réaffichée avec l'explication et l'état actuel, relu dans la base.
- Salles : le formulaire ne change pas l'état actif (`updateDetails`), et `changeActive` ne change que lui. La confirmation compte les réservations en attente ou confirmées qui ne sont pas terminées.
- Équipements : ajouter et renommer (`PUT /api/equipments/{id}`), pas de suppression.
- Mots de passe : jamais dans un formulaire réaffiché ni dans le modèle (`UserForm` n'en contient pas). `changePassword` est séparé de `update`.
- Historique : `BookingFilter` ; les filtres sont dans l'adresse et la pagination les garde. Pas de `JpaSpecificationExecutor` : il rend `repository.delete(any())` ambigu dans les tests.
- `MenuAdvice` donne le nom, le rôle et les compteurs à l'en-tête, aussi sur les pages d'erreur. Si la base ne répond pas, l'en-tête affiche moins de choses, mais la page d'erreur marche.
- Sessions ouvertes : `SessionAccountFilter` relit le compte dans la base à chaque requête d'une page (pas pour les fichiers publics). Nouveau rôle : il s'applique tout de suite. Nouveau mot de passe ou compte introuvable : la session est fermée, retour à `/login`.
  - La session garde une empreinte SHA-256 du hash (`AccountDetails`), jamais le hash. Tout autre type de compte est refusé : dans les tests, utiliser `user(new AccountDetails(...))`.
  - Marche avec plusieurs instances, car la base est partagée. Mais les sessions restent dans la mémoire de chaque instance : il faudra des « sticky sessions » à l'étape 7.
  - Le filtre n'est pas un bean (Spring Boot le lancerait aussi hors de la sécurité) et ne tourne pas pour `/error`, qui doit marcher sans la base.
  - Un admin qui change son propre mot de passe doit aussi se reconnecter.
- Tests en vrai sans toucher à la base `campusbook` : créer une base temporaire et la donner avec `DB_URL`, puis supprimer seulement cette base.
- Aucune migration ni dépendance n'a été nécessaire.

## Les quatre améliorations (demandées avec la partie B) — **fait**
1. Limite de l'étudiant : le message dit combien d'heures sont déjà réservées ce jour-là et combien il en reste. Si la durée demandée dépasse à elle seule la limite, ce message passe avant celui du conflit.
2. L'en-tête affiche le nom et le rôle de la personne connectée, sur ordinateur et sur téléphone.
3. Salle prise : le message donne les heures en conflit (`La salle est réservée de 14:00 à 16:00.`), jamais le nom ni le motif de l'autre personne.
4. Un test vérifie que le planning, la recherche et la réservation donnent la même réponse (libre à 13h, réservée à 14h) : `SlotAgreementIT`.

Les messages 1 et 3 sont écrits dans `BookingService`, donc identiques dans l'API et dans les pages.

## Tests, couverture et Swagger (étape 6)
- `...Test` : test unitaire (Mockito, sans Spring, sans base ni Docker), lancé par `.\mvnw.cmd test`. `...IT` : test d'intégration avec `@IntegrationTest`, lancé seulement par `.\mvnw.cmd verify`. Docker doit tourner, mais pas la base de `compose.yaml`.
- `PostgresTestConfig` : un seul conteneur `postgres:17-alpine` pour toute la suite (données en mémoire), Flyway y applique les vraies migrations. Garder la même image que `compose.yaml`.
- `src/test/resources/config/application.properties` met une adresse de base impossible : un test qui oublie `@IntegrationTest` échoue au lieu de toucher à `campusbook`.
- Chaque configuration Spring différente (`@MockitoBean`, `@TestBean`...) démarre un nouveau contexte, lent. Pour l'heure fixe, réutiliser `FixedClock`.
- `BookingJourneyIT` : parcours complet par l'API, sans mock. Les actions simultanées sont dans `BookingTransactionIT`, tous les droits par adresse dans `SecurityIT`.
- JaCoCo : unitaires et intégration réunis, 70 % des lignes au minimum (`coverage.minimum` dans `pom.xml`), sinon `verify` échoue. Aucune classe exclue. Rapport : `target/site/jacoco/index.html`.
- Swagger : `/swagger-ui.html`, avec login. Il décrit seulement `/api/**`. Le bouton « Authorize » (HTTP Basic) est nécessaire, car l'API ignore la session. La CSP stricte bloque quelques icônes de Swagger : c'est voulu, ne pas l'affaiblir pour ça.
- Dépendances ajoutées : `springdoc-openapi-starter-webmvc-ui`, `testcontainers-postgresql` (test) et le plugin JaCoCo. Aucune migration n'a été nécessaire.

## Collection Postman
- `postman/` : collection (v2.1) et environnement. Mode d'emploi dans `README.md`. Un endpoint `/api` ajouté ou modifié doit l'être aussi dans la collection.
- `demoPassword` reste **vide** dans Git : ne jamais y écrire de mot de passe, ni exporter l'environnement rempli.
- `.postman/`, `postman/collections/`, `postman/environments/` et `postman/globals/` sont créés par l'application Postman et peuvent contenir le mot de passe de démo : ils restent dans `.gitignore`. Ne jamais les ouvrir, les afficher, les supprimer ni les ajouter à Git (pas de `git add -f`). Seuls les deux fichiers `postman/campusbook.postman_*.json` sont suivis.
- Chaque dossier marche seul, vérifie ses codes HTTP et nettoie ce qu'il crée. La date vient du serveur (`GET /api/planning`), et l'étudiant réserve le premier jour libre à partir de demain.
- Rien ne se supprime par l'API : la salle `TEST Postman`, l'équipement et le compte de test sont réutilisés ; « Parcours complet » laisse une salle désactivée par lancement.
- Vérification : Newman avec `npx`, sur une base temporaire (`DB_URL`), jamais sur `campusbook`.

## Docker et CI (étape 7, partie A)
- `Dockerfile` : build avec le JDK 21, puis image finale : Alpine vide et le dossier du JRE 21 (l'image Temurin complète apportait des failles HIGH dans des paquets inutiles), avec `apk upgrade`. Utilisateur 10001, port 8080. Les dépendances et notre code sont dans des couches séparées. Les tests ne tournent pas dans ce build : la CI les lance avant.
- Taille : environ 250 Mo de fichiers (limite : 300). Docker Desktop affiche plus (« DISK USAGE »), car il ajoute la copie compressée.
- Mémoire : `MaxRAMPercentage=50`, donc 256 Mo de heap pour 512 Mo (taille prévue sur AWS). Le reste sert aux classes, aux threads et au JIT. Heap plein : le processus s'arrête.
- `compose.yaml` : l'app est dans le profil `app`. Sans ce profil, seule la base démarre. Port du PC : `APP_PORT` (8081 par défaut), pas `SERVER_PORT`, qui sert au lancement avec Maven. `start_period` de 240 s : le démarrage a pris plus de 2 minutes sur un PC chargé.
- Essayer la pile sans toucher à `campusbook` : autre projet (`docker compose -p ...`), autres ports (fichier avec `ports: !override`), puis supprimer seulement le volume de ce projet, par son nom.
- `.env` est ignoré par Git et par le build de l'image.
- CI (`.github/workflows/ci.yml`) : job `tests` (`mvnw verify`, artefacts `jacoco-report` et `campusbook-jar`, utilisé à l'étape 8), puis job `image` (build et Trivy). Aucun secret, `contents: read`. Chaque action est fixée par le SHA complet du commit, avec la version en commentaire.
- Trivy bloque sur HIGH et CRITICAL, sauf les failles sans correctif (`ignore-unfixed`). Une faille se corrige par une mise à jour. Pas de `.trivyignore` sans demander.

## Étapes du projet
1. Salles et équipements — **fait**
2. Login et rôles — **fait**
3. Réservation, recherche et limites — **fait**
4. Validation, historique, notifications — **fait**
5. Interface web et planning du jour — **fait**
   - Partie A, pages des utilisateurs et mode démo — **fait**
   - Partie B, pages de l'admin et quatre améliorations — **fait**
6. Tests d'intégration et couverture 70 % — **fait**
7. Docker, CI/CD, Terraform, AWS
   - Partie A, Docker et CI — **fait**
   - Partie B, Terraform, AWS et déploiement
8. Ansible

Avancer une étape à la fois, et attendre l'accord avant de commencer la suivante.

## Commandes utiles
```powershell
docker compose up -d --wait
docker compose --profile app up -d --build --wait   # base et application, port 8081
.\mvnw.cmd test     # tests unitaires
.\mvnw.cmd verify   # tous les tests et la couverture (Docker obligatoire)
$env:SERVER_PORT = "8081"; .\mvnw.cmd spring-boot:run
# Mode démo : ajouter $env:SPRING_PROFILES_ACTIVE = "demo" et $env:APP_DEMO_PASSWORD
```
