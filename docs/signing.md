# Release signing

Android installs an update only when it is signed with the same key, so **the key must never change**. It never goes in this repository.

## Create the key (once)

```sh
mkdir -p ~/.config/pocket
keytool -genkeypair -keystore ~/.config/pocket/release.keystore \
  -alias pocket -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=Pocket"
```

Keep the password in your password manager, and a copy of the keystore, without the password, in the private repository `pocket-secrets`.

## GitHub Actions secrets

```sh
gh secret set POCKET_KEYSTORE_BASE64 < <(base64 -w0 ~/.config/pocket/release.keystore)
gh secret set POCKET_KEYSTORE_PASSWORD
gh secret set POCKET_KEY_ALIAS --body pocket
gh secret set POCKET_KEY_PASSWORD
```

## Release

Raise `versionCode` and `versionName` in `app/build.gradle.kts`, add a section to `CHANGELOG.md`, then:

```sh
git tag v1.0.0 && git push origin v1.0.0
```

The Release workflow tests, builds, signs and publishes the APK.
