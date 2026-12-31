# Cosmyx (Fabric 26.1)

Mod client : importe tes cosmétiques Blockbench (`model.bbmodel` + `texture.png`) et vois ceux des autres joueurs qui ont le mod, sur n'importe quel serveur.

## 1. Compiler
Prérequis : **JDK 25** et **Gradle 9.8** (ou plus récent). Double-clique sur `compiler.bat` (corrige le chemin de Gradle à l'intérieur si besoin) ou lance :
```
gradle build
```
Le jar est dans `build/libs/cosmyx-1.0.0.jar` (prends celui sans `-sources`) : mets-le dans le dossier `mods` avec Fabric API.
Si Gradle ne trouve pas une version, vérifie `gradle.properties` sur https://fabricmc.net/develop/.

## 2. Utiliser un cosmétique
Range chaque modèle (dossier ou .zip) dans le dossier de sa partie du corps :
```
.minecraft/cosmetics/head/          tête
.minecraft/cosmetics/torso/         torse
.minecraft/cosmetics/left_arm/      bras gauche
.minecraft/cosmetics/right_arm/     bras droit
.minecraft/cosmetics/left_leg/      jambe gauche
.minecraft/cosmetics/right_leg/     jambe droite
```
Un modèle = un `.bbmodel` + sa texture PNG (n'importe quel nom), ou le `.bbmodel` seul si la texture est dedans.

En jeu : **Options > Personnalisation du skin > Cosmétiques** (ou touche **K**, ou `/cosmetic`), clique sur une partie du corps puis sur un ou plusieurs modèles (5 maximum par partie ; reclique pour retirer).

Commandes : `/cosmetic equip <partie> <nom>`, `/cosmetic remove <partie>`, `/cosmetic refresh`.

### Dans Blockbench
- Format **Free Model**. Le **Box UV** n'est plus obligatoire : les UV par face (réglage par défaut) marchent aussi, avec rotation et faces sans texture.
- Textures de n'importe quelle taille (512x512 max) : les UV sont lus dans la résolution du projet.
- Max 128 cubes, texture PNG max 512 Ko.
- **Tu modélises aux vraies coordonnées du joueur** (il regarde vers le nord, pieds en y = 0) :

| Partie | Zone du corps |
|---|---|
| tête | x -4 à 4, y 24 à 32, z -4 à 4 |
| torse | x -4 à 4, y 12 à 24, z -2 à 2 (un cartable : à partir de z = 2) |
| bras droit | x 4 à 8, y 12 à 24, z -2 à 2 |
| bras gauche | x -8 à -4, y 12 à 24, z -2 à 2 |
| jambe droite | x 0 à 4, y 0 à 12, z -2 à 2 |
| jambe gauche | x -4 à 0, y 0 à 12, z -2 à 2 |

Le cosmétique suit sa partie du corps : un bracelet sur le bras bouge avec le bras.

## 3. Voir les cosmétiques des autres (serveur relais)
Les serveurs Minecraft ne transportent pas les cosmétiques : comme Lunar/Badlion, il faut un petit serveur relais.
```
cd backend
node server.js            # port 8787, Node 18+
```
Chaque joueur met l'adresse dans `.minecraft/config/cosmyx.json` (`"backend": "https://ton-relais.exemple"`).
Le relais vérifie le compte via les serveurs de session Mojang (comme une connexion à un serveur), donc personne ne peut publier à ta place. Compte premium obligatoire pour publier ; tout le monde peut voir.
`DEV_AUTH=1 node server.js` désactive la vérification : uniquement pour tester en local.
En production, mets-le derrière HTTPS.

## Limites connues
- UV par face non supportés (Box UV seulement). Rotations de cubes/groupes non testées.
- Deux emplacements : tête et torse.
- Si tu mets à jour le mod, redémarre aussi le serveur relais avec le nouveau `server.js`.

## Animations (onglet « Animer » de Blockbench)

Les animations créées dans Blockbench sont jouées en jeu sur les groupes (os) du modèle :
rotation, position et échelle, avec interpolation linéaire, pas à pas (step), catmullrom et bézier.
- `loop` tourne en boucle, `hold` s'arrête sur la dernière image, `once` joue une fois puis revient à la pose de repos.
- Toutes les animations du modèle jouent en même temps (additives). Un nom qui commence par `_` est ignoré.
- Seuls les nombres sont gérés : une expression Molang vaut 0. Seuls les groupes s'animent (pas les cubes seuls).
- Limites (modèles venant d'autres joueurs) : 16 animations, 2048 keyframes au total.

Si la texture a une « UV Size » différente de la résolution du projet (Edit UV Size), c'est celle de la texture qui est utilisée.

## Version Minecraft 26.1

Cette copie du projet vise **Minecraft 26.1** (noms Mojang, Java 25, Loom 1.15, Gradle 9.4+). Le jar compile fonctionne aussi sur 26.1.1 et 26.1.2. Par rapport a la 26.2, `setScreen` et `getChat` sont encore sur `Minecraft` / `Gui`.
Elle n'a jamais ete compilee ici : si la compilation echoue, envoie les lignes `error:`. Le serveur relais (`backend/`) est identique a la version 1.21.11.

## Icone et description dans le menu

Dans le dossier (ou le zip) d'un cosmetique, tu peux ajouter :
- `icon.png` (ou `pack.png`) : l'icone affichee dans la liste, comme les packs de ressources (32x32 ou 64x64 conseille). Sans icone, celle du mod est utilisee.
- `description.txt` : une ligne de description. Sans description, le menu affiche « Cosmetique - <emplacement> ».

Exemple : `cosmetics/head/monchapeau/` contient `model.bbmodel`, `texture.png`, `icon.png`, `description.txt`.
La liste est scrollable a la molette, avec « Selectionnes » en haut et « Disponibles » dessous.

## Licence

Cosmyx par Mininator, tous droits reserves. Le code est visible mais ne peut pas etre republie, copie ou modifie sans accord. Toute utilisation autorisee doit citer "Cosmyx par Mininator". Voir le fichier `LICENSE` (francais et anglais).
