# PhoneAutoBrightness

Application Android native en français, hors ligne, pour ajuster la luminosité globale selon la lumière ambiante. Version expérimentale 0.1.1 pour Android 8 et suivants (minSdk 26, cible 35). Aucun essai physique à ce stade.

[APK de test signé](dist/PhoneAutoBrightness.apk) · 41423 octets · SHA-256 `323b354164a5faf9571cedc722ddc24ad6dd1db1b81a3f59f4ee85095da02f9a`

## Prise en main

1. Installer l’APK sur un appareil de test. Lancer l’application et toucher **Activer**. Autoriser la modification des réglages système puis revenir dans l’application.
2. Choisir le profil. Le profil Personnalisé expose cinq points de 0 à 10 000 lux. Le minimum et le maximum s’appliquent après interpolation logarithmique et apprentissage.
3. Corriger la luminosité depuis Android pour apprendre une préférence. La correction est locale au profil et au point le plus proche. La commande automatique reprend après 20 secondes. Les corrections peuvent être effacées.
4. Ajouter la tuile **Luminosité auto** depuis la modification des réglages rapides. La reprise après redémarrage est facultative.
5. Toucher **Désactiver** avant de désinstaller ou de révoquer l’autorisation. En cas d’arrêt forcé, rétablir si nécessaire le mode automatique dans les paramètres Android. Si la restauration est en attente, réautoriser l’application et la rouvrir.

## Architecture et arbitrages

Le réglage de fenêtre ne couvre que l’activité visible. Les tâches différées ne permettent pas de répondre aux changements soudains. Le service de premier plan suit les événements du capteur et les changements de réglage, même quand une autre activité est visible. Il passe Android en mode manuel après sauvegarde. Aucun réveil programmé, verrou de veille ou accès réseau. Une notification est fournie au système, dont la visibilité dépend des réglages Android.

Les capteurs sur changement conservent un seul abonnement. Pour les capteurs continus, la période demandée passe de 120 ms à 500 ms après 3,5 s de stabilité, ou 800 ms en économie d’énergie. Le matériel décide de la cadence effective. Le capteur est libéré écran éteint. L’hystérésis s’adapte au bruit relatif des petites fluctuations. Cette auto-calibration logicielle ne mesure pas l’erreur absolue du capteur. Les mesures impossibles sont rejetées et les changements rapprochés regroupés avant une rampe de 85 ms par pas. Une pointe plausible et isolée peut encore provoquer un ajustement.

Android ne fournit pas l’auteur d’une écriture de luminosité. Une correction externe peut donc être apprise par erreur. L’apprentissage est suspendu en économie d’énergie. Une seconde réactivation du mode natif en moins d’une minute arrête le pilotage et conserve le choix Android. À partir d’Android 10, un état thermique sévère suspend les mesures. Les limites matérielles et thermiques restent applicables.

## Permissions du manifeste

| Permission android.permission | Usage |
|---|---|
| WRITE_SETTINGS | Accès spécial autorisé manuellement, modification et restauration du mode et de la valeur système |
| FOREGROUND_SERVICE | Service visible demandé par l’utilisateur |
| FOREGROUND_SERVICE_SPECIAL_USE | Type spécifique pour le contrôle global continu sur Android 14 et suivants |
| RECEIVE_BOOT_COMPLETED | Relance facultative ou restauration après redémarrage |

BIND_QUICK_SETTINGS_TILE protège la tuile côté système. L’application ne demande pas cette permission. Aucun accès Internet, caméra, micro, position, publicité ou télémétrie. Les préférences sont privées et la sauvegarde Android désactivée.

## Compilation

Ouvrir la racine dans Android Studio avec JDK 17, plateforme Android 35 et Build Tools 35.0.0. Le premier téléchargement Gradle requiert le réseau sur le poste de développement.

```sh
./gradlew testDebugUnitTest assembleDebug
# Windows : gradlew.bat testDebugUnitTest assembleDebug
```

Résultat dans `app/build/outputs/apk/debug/app-debug.apk`. Pour une diffusion, configurer sa propre clé puis générer un APK signé avec Android Studio en variante release (R8). Le fichier dist est compilé directement avec Kotlin 2.0.20, AAPT2, R8 et apksigner du SDK 35, signé avec une clé de test locale. Une autre signature impose une désinstallation préalable qui efface les préférences. La CI construit séparément la variante debug.

## Validation

Huit tests JUnit couvrent monotonie, bornes, filtrage et apprentissage. Pour le test fonctionnel, utiliser un appareil de développement déverrouillé avec capteur, permission accordée, application désactivée et bouton visible. Exécuter `python3 tests/device.py` avec ADB sur le poste. Le script modifie temporairement la luminosité et contrôle service, mode et restauration. ADB sert uniquement aux essais.

À vérifier physiquement sur chaque modèle avant diffusion :

- Masquer le capteur, puis passer en pleine lumière. Observer les lux, la rampe et les bornes. Vérifier la stabilité en lumière fixe.
- Balayer l’activité des récents, verrouiller 5 min puis déverrouiller. Vérifier la reprise et comparer les compteurs du diagnostic.
- Tester batterie faible, économie, thème sombre, correction manuelle, tuile, retrait d’autorisation et les deux options au redémarrage.
- Vérifier le retour aux réglages Android sans capteur et la restauration après désactivation.

## Énergie et compatibilité

Aucune consommation réelle mesurée. Les compteurs de mesures et d’écritures ne représentent pas des mAh. Comparer trois paires de journées de 24 h, en alternant gestion native et application sur le même appareil, charge initiale, température, réseau, contenu, éclairage et durée écran allumé comparables. Relever avant et après chaque session `adb shell dumpsys battery` et `adb shell dumpsys batterystats --charged`. Si disponible, calculer la différence du compteur de charge en µAh divisée par 1000. Rapporter médiane et étendue des écarts app moins natif, temps CPU du paquet et temps d’écran. Isoler aussi le coût du service à luminosité identique avec minimum égal au maximum. Éviter la recharge USB pendant les sessions.

Le pourcentage indique la valeur système sur 255, sans mesure de luminance de la dalle. Certaines fenêtres, le HDR, les surcouches et les limites de batterie peuvent prévaloir. Sans capteur, le pilotage est désactivé et un raccourci ouvre les réglages. La survie après arrêt forcé, restriction constructeur ou suppression des récents n’est pas garantie. La reprise au démarrage dépend de la livraison de BOOT_COMPLETED après déverrouillage.

Si le service est interrompu, vérifier dans la fiche de l’application les restrictions de batterie sur Pixel et Motorola, les applications en veille sur Samsung, le démarrage automatique sur Xiaomi/Redmi/Poco, la gestion du lancement sur Honor et l’activité en arrière-plan sur OnePlus/Oppo/Realme. Les intitulés varient par version. Ne modifier ces options qu’en cas de problème constaté. Aucun modèle n’est certifié. La publication sur Google Play nécessitera une justification du type specialUse.

[Capteurs Android](https://developer.android.com/develop/sensors-and-location/sensors/sensors_overview) · [Services de premier plan](https://developer.android.com/develop/background-work/services/fgs/service-types)
