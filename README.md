# campusbook

[![CI](https://github.com/OUMA-ch/campusbook/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/OUMA-ch/campusbook/actions/workflows/ci.yml)

Application de réservation de salles pour un campus.

## Lancer avec Docker

Il faut seulement Docker (ni Java, ni Maven). Dans PowerShell :

```powershell
docker compose --profile app up -d --build --wait
```

L'application est sur `http://localhost:8081`. Elle démarre après la base, et la commande rend la main quand les deux répondent.

Réglages, à définir dans le terminal avant la commande :

| Variable | Rôle |
|---|---|
| `APP_PORT` | Port sur le PC (8081 par défaut) |
| `APP_ADMIN_NAME`, `APP_ADMIN_EMAIL`, `APP_ADMIN_PASSWORD` | Premier compte admin, créé seulement si aucun admin n'existe |
| `SPRING_PROFILES_ACTIVE=demo` et `APP_DEMO_PASSWORD` | Comptes et données de démo |

Arrêter l'application en gardant la base : `docker compose stop app`. Ne pas utiliser `down -v` : cela supprime les données.

Pour développer, `docker compose up -d --wait` lance toujours seulement la base (port 5433).

## Pipeline CI

Le fichier `.github/workflows/ci.yml` se lance à chaque push sur `main` et à chaque pull request.

1. **Tests and coverage** : installe Java 21 (dépendances Maven en cache), puis lance `./mvnw verify`, c'est-à-dire tous les tests et 70 % de couverture au minimum. Le rapport JaCoCo et le JAR sont gardés 14 jours (page du lancement, « Artifacts »). En cas d'échec, les rapports de tests aussi.
2. **Docker image and Trivy scan** : seulement si les tests passent. Construit l'image, puis Trivy cherche les failles connues dans le système, Java et les bibliothèques, et les secrets oubliés. Une faille HIGH ou CRITICAL fait échouer le pipeline.

Une faille sans correctif disponible ne bloque pas : aucune mise à jour ne peut la corriger. Dès qu'un correctif existe, elle bloque.

Le pipeline a seulement le droit de lire le code et n'utilise aucun secret. Les actions sont fixées par le SHA de leur commit, car un tag peut être déplacé vers un autre code.

## Tests

```powershell
.\mvnw.cmd test     # tests unitaires : rapides, sans base ni Docker
.\mvnw.cmd verify   # tous les tests, puis 70 % de couverture au minimum
```

`verify` a besoin de Docker : il crée une base PostgreSQL temporaire et ne touche jamais à la base `campusbook`. Le rapport de couverture est dans `target/site/jacoco/index.html`.

## Tester l'API avec Swagger

Ouvrir `http://localhost:8081/swagger-ui.html` et se connecter, puis cliquer sur **Authorize** et entrer le même email et le même mot de passe.

## Tester l'API avec Postman

La collection couvre tous les endpoints `/api`. Elle utilise les comptes de démo.

1. Lancer la base, puis l'application avec le profil `demo` (PowerShell) :

   ```powershell
   docker compose up -d --wait
   $env:SERVER_PORT = "8081"
   $env:SPRING_PROFILES_ACTIVE = "demo"
   $env:APP_DEMO_PASSWORD = Read-Host "Mot de passe de démo (8 caractères au minimum)"
   .\mvnw.cmd spring-boot:run
   ```

2. Dans Postman, **Import** : choisir les deux fichiers du dossier `postman/`.
3. Choisir l'environnement **CampusBook local**, puis remplir `demoPassword` avec le même mot de passe. Dans Postman, le garder local (« Current value ») et ne jamais l'exporter dans Git.
4. Lancer toute la collection (**Run collection**), ou un seul dossier. Les requêtes d'un dossier se lancent dans l'ordre, car elles se transmettent les ids.

Les dossiers :

- **Salles**, **Équipements**, **Utilisateurs**, **Réservations**, **Notifications** : les endpoints.
- **Parcours complet** : l'admin crée une salle, l'étudiant réserve, l'admin accepte, l'étudiant est prévenu, puis nettoyage.
- **Erreurs attendues** : 400, 401, 403, 404, 409 et la limite de l'étudiant.

L'étudiant réserve demain. S'il a déjà une réservation demain, la collection prend le premier jour libre, car il a droit à 2 heures par jour.

Rien n'est jamais supprimé dans CampusBook. Après un lancement, il reste donc des données dont le nom commence par `TEST Postman` : des réservations annulées ou refusées, des salles désactivées (une nouvelle par « Parcours complet »), un équipement et un compte réutilisés à chaque fois. Le dossier **Notifications** marque comme lue la dernière notification de l'étudiant.

### Sans Postman, avec Newman

Il faut Node.js. Dans un deuxième terminal, pendant que l'application tourne :

```powershell
$env:APP_DEMO_PASSWORD = Read-Host "Mot de passe de démo"
npx newman run postman/campusbook.postman_collection.json -e postman/campusbook.postman_environment.json --env-var "demoPassword=$env:APP_DEMO_PASSWORD"
```
