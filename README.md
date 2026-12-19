# 💧 À boire !

*…crient tes plantes, été comme hiver.*

Appli Android 100 % locale pour ne pas oublier d'arroser les plantes rentrées pour l'hiver.

- Une fiche par plante : photo, espèce (36 au choix), taille du pot.
- Fréquence calculée selon l'espèce et le pot, ou réglée à la main.
- Une notification par jour à l'heure choisie, qui regroupe les plantes à arroser, avec trois boutons : **J'y vais**, **Dans 3 h**, **Demain matin**.
- Bouton 💧 « Arrosée » : la date du prochain arrosage est recalculée (on peut annuler).
- Sans réaction de ta part, le rappel revient le lendemain.

Aucune donnée ne quitte le téléphone : pas de compte, pas d'accès Internet.

## Installation

1. Onglet **Actions** : attendre que le build passe au vert (environ 5 min).
2. Onglet **Releases** : sur le téléphone, télécharger `plantes-hiver.apk`.
3. Ouvrir le fichier. Android demande d'autoriser l'installation depuis le navigateur ou « Mes fichiers » : accepter.
4. Au premier lancement, autoriser les notifications.
5. Conseil Samsung : Paramètres › Applications › À boire ! › Batterie › **Non restreinte**.

Les mises à jour s'installent par-dessus la version précédente sans perdre les plantes, car l'appli est toujours signée avec la même clé (`app/debug.keystore`).

## Technique

Kotlin + Jetpack Compose, minSdk 26 (Android 8). Les données sont stockées en JSON dans le dossier privé de l'appli. Les rappels utilisent AlarmManager et sont reprogrammés au redémarrage du téléphone.
