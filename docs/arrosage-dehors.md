# Fonction suivante : arrosage des plantes dehors selon la météo

Statut : conception, rien de codé. Les données utiles (pluie et évapotranspiration ET0 sur 7 jours passés et 16 jours à venir) sont déjà téléchargées par la version 1.1.

## Principe : un bilan hydrique par pot

Chaque pot est traité comme un petit réservoir.

- **Réserve utile** du pot ≈ 25 % de son volume (terreau standard). Exemples : pot M (2 L) → 500 ml, pot XL (15 L) → 3,75 L.
- **Pertes du jour** = ET0 (mm) × Kc × surface évaporante (m²) × 1000 → en ml.
  - Kc (coefficient de la plante) : 0,5 pour les plantes grasses ou en repos (`dry`), 0,8 pour les autres.
  - Surface évaporante : la surface du pot × un facteur de feuillage (1,5 par défaut), parce qu'une plante déborde de son pot.
  - Surface du pot : S ≈ 0,008 m², M ≈ 0,02 m², L ≈ 0,05 m², XL ≈ 0,1 m².
- **Apport de la pluie** = pluie (mm) × surface du pot × 1000 × 0,7 (une partie rebondit sur le feuillage). L'apport est nul si la plante est à l'abri de la pluie.
- **Déficit** : chaque jour, déficit = déficit + pertes − pluie, borné entre 0 et la réserve. Le surplus s'écoule par le trou du pot.

## Rappel

- **Seuil d'arrosage** : arroser quand le déficit atteint 50 % de la réserve.
- **Volume à apporter** : le déficit du moment, affiché en ml.
- **Anticipation** : on applique le même bilan aux prévisions pour donner la date du prochain arrosage. Si plus de 5 mm de pluie sont prévus dans les 24 h, on reporte.
- **Après un arrosage** coché « Arrosée », le déficit repart de 0.
- **Notification** : la même que pour les plantes rentrées, avec le volume calculé.

## Points à trancher avant de coder

1. **Abri de la pluie** : ajouter une option par plante, « sous un avant-toit / à l'abri de la pluie » ? C'est indispensable, car sans elle le calcul surestime la pluie reçue.
2. **Point de départ** : à la sortie d'une plante, considérer le pot plein (déficit 0) ou repartir de la date du dernier arrosage ?
3. **Canicule** : ajouter une alerte au-dessus d'un certain seuil, par exemple 32 °C ?
4. **Calibrage** : le modèle est simplifié. Il faudra le comparer pendant 2 ou 3 semaines au test du doigt, puis ajuster le facteur de feuillage et le Kc.

## Limites connues

- Les prévisions de pluie sont incertaines au-delà de 3 à 4 jours.
- Les « relevés » des 7 derniers jours sont des estimations du modèle Open-Meteo, pas les mesures d'une station Météo-France.
- Le vent, l'exposition plein soleil et la matière du pot (terre cuite ou plastique) ne sont pas pris en compte.
