# Čistač

Android aplikacija za čišćenje galerije: svajp desno zadrži, lijevo u kantu, pa sve odjednom u sistemsku kantu (30 dana).

- Kotlin, Jetpack Compose, Material 3, Room, Coil 3, Media3
- Čita samo metapodatke galerije; ništa ne šalje s telefona
- Android 13+ (minSdk 33)

## Instalacija

Preuzmi `cistac.apk` iz zadnjeg [releasea](../../releases/latest) i otvori ga na telefonu.
Nove verzije aplikacija sama nađe u Postavkama.

## Build

```
./gradlew :app:assembleRelease :app:testDebugUnitTest
```
