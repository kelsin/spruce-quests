# Quests for Android

Android port of the Quests app.

## Signing

Release APKs are signed in CI with a key held in four Actions secrets: `ANDROID_KEYSTORE_BASE64`,
`ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`. Create the key and the secrets once, on
your Mac, signed in to `op` and `gh`:

```bash
android/scripts/setup-signing.sh       # writes ~/Documents/quests-android-release.jks
```

The script finds Homebrew's `openjdk@17` itself, then:

- creates a 1Password Password item "Android Quest Keystore and Password" whose generated password is the store and key
  password. Its "Release signing" section holds the keystore file, the key alias (`quests-android`), the keystore type,
  the certificate SHA-256 and the GitHub repo and secret names;
- generates the keystore outside the repo and sets the four secrets in `kelsin/quests` (override with `REPO`; the vault
  defaults to `Private`, override with `OP_VAULT`);
- checks that the file attached in 1Password is byte-identical to the keystore.

No password appears on a command line or in the output. Keep that keystore: Android won't install an update signed with
a different key over an existing install.

To build a signed release locally, export the same four values (with `ANDROID_KEYSTORE_FILE` as the keystore's path
instead of base64) and run `./gradlew assembleRelease` in `android/`.

## Releases

Releases are made by [release-please](https://github.com/googleapis/release-please). The Android app and the spruce
app share one version and one release:

- Use [Conventional Commits](https://www.conventionalcommits.org) for commits and PR titles.
- Each push to `main` updates the release PR. Merging it tags `v<version>`, creates the GitHub release and attaches
  both `quests.zip` and the signed `quests-android-v<version>.apk`.
- Run `scripts/setup-signing.sh` before merging the first release PR that includes the app, otherwise `release-apk`
  fails on missing secrets (re-run the job after setting them).
- Never edit the root `version.txt` or the manifest by hand. Gradle reads `versionName` from the root `version.txt`,
  and `versionCode` is computed from it (`1.2.3` gives `1002003`).
