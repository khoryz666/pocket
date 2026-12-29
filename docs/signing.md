# Release signing

The release keystore never goes in this repository. Android only installs updates signed with the
same key, so **the key must never change**. Lose it and nobody can update without removing the app
first, which also removes their lists.

## Create the keystore (once)

```sh
mkdir -p ~/.config/pocket
keytool -genkeypair -keystore ~/.config/pocket/release.keystore \
  -alias pocket -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=Pocket"
```

Keep the password in your password manager. Keep a copy of the keystore, without the password, in
the private repository `pocket-secrets`.

## GitHub Actions secrets

The `Release` workflow (on `v*` tags) needs four repository secrets.

```sh
gh secret set POCKET_KEYSTORE_BASE64 < <(base64 -w0 ~/.config/pocket/release.keystore)
gh secret set POCKET_KEYSTORE_PASSWORD
gh secret set POCKET_KEY_ALIAS --body pocket
gh secret set POCKET_KEY_PASSWORD
```

`CI` (on push) has no secrets and signs with a debug key. The steps for a release are in the
[README](../README.md#release).
