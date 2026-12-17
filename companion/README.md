# Dartist Widget Companion

Application Android compagnon permettant de recevoir une configuration JSON
exportée depuis le Studio Widgets et de placer un widget personnalisé sur
l'écran d'accueil. Version actuelle : **1.2.0**.

Chaque widget placé garde **sa propre configuration** : on peut donc placer
plusieurs widgets avec des styles différents. Le widget affiche le titre,
l'heure (mise à jour automatiquement par Android, minute par minute), la
date et le niveau de batterie avec l'état de charge. Il s'adapte à sa taille
(titre masqué en format très compact, textes agrandis en grand format).

Actions au toucher (fixes, jamais lues depuis le JSON) : le fond ouvre le
companion, l'heure ouvre l'horloge, la date le calendrier, la batterie les
réglages batterie.

## Build

Depuis ce dossier, avec JDK 17 et Android SDK 35 :

```bash
gradle assembleDebug
gradle testDebugUnitTest   # tests des parseurs (configuration + mise à jour)
```

APK : `app/build/outputs/apk/debug/app-debug.apk`

Le workflow GitHub Actions construit automatiquement l'APK à chaque
modification du dossier `companion/`. Le fichier est disponible dans les
artefacts du workflow.

## Transfert depuis le site

Lien profond : `dartistwidget://import?data=<base64url-json>`
(le padding `=` du base64url est optionnel). Un partage JSON
(`ACTION_SEND`, fichier ou texte) est aussi accepté. Taille maximale du
JSON : 32 768 caractères.

Le JSON doit utiliser le schéma `dartist-widget-v1`. Android demande
toujours une confirmation utilisateur pour épingler le widget. Si le lanceur
ne prend pas en charge l'épinglage direct, ajouter le widget « Widget
Dartist » depuis le sélecteur de widgets : l'écran de configuration propose
alors la dernière configuration importée, ou un des trois exemples intégrés
(horloge verre, batterie, calendrier) pour tester sans le Studio.

## Format de configuration

Exemple complet :

```json
{
  "schema": "dartist-widget-v1",
  "model": {
    "name": "Horloge verre",
    "type": "clock",
    "style": {
      "backgroundColor": "#1B2A3A",
      "textColor": "#FFFFFF",
      "accentColor": "#6EE7FF",
      "opacity": 0.55,
      "cornerRadius": 28,
      "glass": true,
      "showTitle": true,
      "showTime": true,
      "showDate": true,
      "showBattery": true
    }
  }
}
```

L'ancien format minimal reste compatible : seuls `schema` et `model.name`
sont nécessaires, tout le reste a des valeurs par défaut.

### Champs supportés

Les champs de style sont cherchés, dans cet ordre, dans `model.style`,
`model.appearance`, `style`, `appearance`, puis directement dans `model`
et à la racine. Plusieurs alias sont acceptés :

| Champ | Alias acceptés | Valeurs |
|---|---|---|
| `name` | `title`, `label` | texte (40 caractères max) |
| `type` | `category`, `kind` | `clock`/`horloge`, `battery`/`batterie`, `calendar`/`calendrier` |
| `backgroundColor` | `bgColor`, `background`, `fond` | couleur (voir ci-dessous) |
| `textColor` | `foregroundColor`, `foreground`, `texte` | couleur |
| `accentColor` | `accent`, `primaryColor` | couleur (titre, contour, batterie en charge) |
| `opacity` | `opacite`, `alpha` | `0.55`, `55` ou `"55 %"` |
| `transparency` | `transparence` | inverse de l'opacité, mêmes formats |
| `cornerRadius` | `radius`, `borderRadius`, `arrondi` | dp, `0` à `64`, `"24dp"` accepté |
| `glass` | `glassEffect`, `effetVerre`, `verre`, ou `effect: "glass"` | booléen |
| `showTitle` / `showTime` / `showDate` / `showBattery` | `titleVisible`, `afficherTitre`, etc. | booléen, `"oui"`/`"non"` acceptés |

Couleurs acceptées : `#RGB`, `#ARGB`, `#RRGGBB`, `#AARRGGBB`,
`rgb(r, g, b)`, `rgba(r, g, b, a)`, `black`/`noir`, `white`/`blanc`,
`transparent`.

Une valeur invalide n'empêche pas l'import : elle est remplacée par la
valeur par défaut et signalée par un avertissement dans l'écran d'import.
Seuls un JSON illisible, trop volumineux ou d'un autre schéma sont refusés,
avec un message d'erreur en français.

**Sécurité** : le JSON ne décrit que l'apparence et les informations
affichées. Aucune URL, aucun nom de package et aucune action venant du JSON
n'est exécuté, car un lien profond peut venir de n'importe quelle
application. Le lien entre une configuration importée et le widget épinglé
est protégé par un token à usage unique.

## Comportement par widget

- À l'épinglage, la configuration importée est liée à l'id du widget créé.
- Depuis le sélecteur de widgets, l'écran de configuration permet de choisir
  la configuration (dernière importée ou exemple) avant validation.
- Le bouton « Appliquer aux widgets placés » recopie la configuration
  affichée sur tous les widgets déjà placés.
- Supprimer un widget supprime sa configuration stockée.
- Les widgets placés par l'ancienne version (configuration unique partagée)
  continuent de fonctionner avec la dernière configuration importée, jusqu'à
  ce qu'une configuration propre leur soit appliquée.

## Mise à jour directe de l'appli

Le bouton « Mettre à jour l'appli » (et une vérification discrète à
l'ouverture, silencieuse en cas d'échec) met le companion à jour depuis
GitHub **sans l'API GitHub** (`api.github.com` est limitée à
60 requêtes/heure en non authentifié). L'appli lit le fichier public
[`update.json`](update.json) en brut sur le CDN GitHub :

```
https://raw.githubusercontent.com/dartist-fr/automa/main/companion/update.json
```

Contenu : `version`, `versionCode`, `apkUrl`, `sha256` (optionnel mais
recommandé) et `notes` (optionnel). Si la version publiée est plus récente
(versionCode prioritaire, sinon comparaison semver), l'appli télécharge
l'APK, vérifie son en-tête et son empreinte SHA-256 si elle est fournie
(refus si différente), puis lance l'installeur Android. Seules les URL
HTTPS vers `raw.githubusercontent.com`, `github.com`,
`objects.githubusercontent.com` et `release-assets.githubusercontent.com`
sont suivies, redirections comprises. Android demande une fois
l'autorisation « installer des applis inconnues » pour Dartist Widgets.

Tant que `update.json` et la release ci-dessous ne sont pas publiés sur
GitHub, le bouton indique proprement qu'aucune mise à jour publiée n'est
trouvée (404), sans erreur technique.

### Publier une mise à jour du companion

Les releases du dépôt servent déjà à l'appli Automa (`v0.15.0`, etc.) :
celles du companion utilisent un tag préfixé **`companion-vX.Y.Z`** pour ne
pas se mélanger.

1. Augmenter `versionCode` et `versionName` dans `app/build.gradle`
   (et la version affichée suit automatiquement).
2. Compiler l'APK final et calculer son SHA-256.
3. Créer la release GitHub `companion-vX.Y.Z` avec l'APK en asset, nommé
   exactement `Dartist-Widget-Companion-X.Y.Z.apk`.
4. Mettre à jour `companion/update.json` sur `main` : nouvelle `version`,
   `versionCode`, `apkUrl` pointant sur l'asset de la release, `sha256`
   de l'APK **finalement publié** (si l'APK est recompilé après coup,
   l'empreinte change et doit être recalculée, sinon l'appli refusera le
   téléchargement), `notes` en français.
5. Ne jamais remplacer l'asset d'une release déjà publiée : corriger par
   une nouvelle version et une nouvelle release.

**Clé de signature stable, indispensable** : Android n'installe une mise
à jour par-dessus l'ancienne que si les deux APK sont signés avec la
**même clé**. La clé debug locale et celle du workflow GitHub Actions sont
différentes : un APK construit par Actions ne s'installera donc pas
par-dessus un APK signé localement, et inversement (désinstallation
obligatoire, widgets à replacer). Pour que la mise à jour directe
fonctionne dans la durée, choisir une seule clé de signature pour toutes
les releases companion et la conserver précieusement (par exemple une clé
dédiée stockée en secret GitHub Actions, utilisée par le workflow) ;
ne jamais committer de clé ni de mot de passe dans le dépôt.

## Limites connues

- L'effet verre est une approximation (voile clair en dégradé + reflet) :
  le flou réel du fond d'écran n'est pas possible dans un widget
  RemoteViews.
- Le pourcentage de batterie se rafraîchit au branchement/débranchement,
  au changement de date/heure/fuseau, et au plus tard toutes les 30 minutes
  (minimum imposé par Android pour les widgets). En décharge, il peut donc
  avoir quelques minutes de retard. L'heure, elle, est toujours à jour.
- L'épinglage direct dépend du lanceur ; sinon passer par le sélecteur de
  widgets.
- Les APK debug signés avec des clés différentes (par exemple artefact
  GitHub Actions puis build local) ne s'installent pas l'un par-dessus
  l'autre : désinstaller l'ancienne version d'abord, puis replacer les
  widgets.
