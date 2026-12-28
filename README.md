# campusbook

Application de réservation de salles pour un campus.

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
