# Release signing policy

The production signing key is intentionally not created until the Android project identity and package ID are verified.

## Required invariants

- Keep the final `applicationId` unchanged after the first stable release.
- Keep one permanent upload/signing keystore for all future updates.
- Increase `versionCode` for every published update.
- Never commit keystore files, passwords, API keys, or signing properties.
- Store the keystore in two separate backups outside the phone.
- Store the base64 keystore and passwords as GitHub Actions Secrets only after the project is ready.

## Planned GitHub Actions secrets

Names will be finalized when the release workflow is added. Expected values:
- Base64-encoded keystore file.
- Keystore password.
- Key alias.
- Key password.

Do not paste secret values into issues, commits, chat logs, or workflow YAML.

## Release verification

Before distributing a release:
1. Build the APK in CI.
2. Verify the APK signing certificate fingerprint.
3. Verify package/application ID and versionCode.
4. Install the APK over the previous build without uninstalling.
5. Confirm app data remains available after the update.

A release is not considered ready until the update-over-install test passes.
