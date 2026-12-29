# apk_market_uploader_kmp

Kotlin Multiplatform desktop starter targeting macOS and Windows with a shared Compose UI.

## Requirements

- JDK 17 or newer (JDK 21 recommended)
- macOS to create a DMG, or Windows to create an MSI

## Run

```shell
./gradlew :composeApp:run
```

## Build

```shell
./gradlew build
```

Create the native installer on its target operating system:

```shell
# macOS
./gradlew :composeApp:packageDmg

# Windows
gradlew.bat :composeApp:packageMsi
```

