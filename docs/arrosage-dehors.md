# Fonction suivante : arrosage des plantes dehors selon la météo

Statut : codé dans la version 1.0.5 (`OutdoorModel` dans Weather.kt). Données : pluie et évapotranspiration ET0 sur les 30 jours passés et les 16 jours à venir (Open-Meteo).

## Principe : un bilan hydrique par pot

Chaque pot est traité comme un petit réservoir.

- **Réserve utile** du pot ≈ 25 % de son volume (terreau standard). Exemples : pot M (2 L) → 500 ml, pot XL (15 L) → 3,75 L.
- **Pertes du jour** = ET0 (mm) × Kc × surface évaporante (m²) × 1000 → en ml.
  - Kc (coefficient de la plante) : 0,5 pour les plantes grasses ou en repos (`dry`), 0,8 pour les autres.
  - Surface évaporante : la surface du pot × un facteur de feuillage (1,5), parce qu'une plante déborde de son pot, × un facteur terrasse plein soleil (1,2) pour la chaleur renvoyée par le sol et les murs.
  - Surface du pot : S ≈ 0,008 m², M ≈ 0,02 m², L ≈ 0,05 m², XL ≈ 0,1 m².
- **Apport de la pluie** = pluie (mm) × surface du pot × 1000 × 0,7 (une partie rebondit sur le feuillage). L'apport est nul si la plante est à l'abri de la pluie.
- **Déficit** : chaque jour, déficit = déficit + pertes − pluie, borné entre 0 et la réserve. Le surplus s'écoule par le trou du pot.

## Rappel

- **Seuil d'arrosage** : arroser quand le déficit atteint 50 % de la réserve.
- **Volume à apporter** : le déficit du moment, affiché en ml.
- **Anticipation** : on applique le même bilan aux prévisions pour donner la date du prochain arrosage. Si plus de 5 mm de pluie sont prévus dans les 24 h, on reporte.
- **Après un arrosage** coché « Arrosée », le déficit repart de 0.
- **Notification** : la même que pour les plantes rentrées, avec le volume calculé.

## Décisions prises

- Toutes les plantes dehors reçoivent la pluie (pas d'option « à l'abri »).
- Une plante qui sort garde la date de son dernier arrosage : le bilan part de cette date.
- Hypothèse unique : terrasse en plein soleil.
- Forte chaleur : avertissement sur la carte si au moins 32 °C sont prévus dans les 3 jours (l'ET0 tient déjà compte de la chaleur dans le calcul).
- Sans météo (pas de commune ou pas de réseau) : on revient à l'intervalle fixe « pièce chauffée » de l'espèce.

## À calibrer

Comparer pendant 2 ou 3 semaines avec le test du doigt, puis ajuster FOLIAGE, TERRACE et Kc.

## Limites connues

- Les prévisions de pluie sont incertaines au-delà de 3 à 4 jours.
- Les « relevés » des 7 derniers jours sont des estimations du modèle Open-Meteo, pas les mesures d'une station Météo-France.
- Le vent, l'exposition plein soleil et la matière du pot (terre cuite ou plastique) ne sont pas pris en compte.
