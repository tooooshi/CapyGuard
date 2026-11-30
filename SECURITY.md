# Security Policy

## Supported Versions

Security fixes are applied to the latest release on the `main` branch.

| Version | Supported |
| :--- | :--- |
| Latest release (`v0.19.x`+) | Yes |
| Older releases | No (please upgrade via Obtainium or GitHub Releases) |

---

## Reporting a Vulnerability

If you discover a security vulnerability, privacy leak, or anti-tamper bypass in CapyGuard (Android app or Manifest V3 browser extension), please report it responsibly:

1. **GitHub Security Advisories (Preferred):**  
   Use **Security → Advisories → Report a vulnerability** on https://github.com/tooooshi/CapyGuard/security/advisories/new so details remain private until a fix is released.
2. **Public Issues (Non-sensitive bugs only):**  
   For general bugs or false positives that do not expose user security or privacy, open a regular issue at https://github.com/tooooshi/CapyGuard/issues.

Please include:
- A clear description of the issue and steps to reproduce
- Affected component (Android APK version / Android OS version, or Browser Extension version)
- Any relevant logs or proof-of-concept details (without including personal data)

---

## Security & Privacy Architecture Notes

- **Zero Server Attack Surface:** CapyGuard has no backend servers, user accounts, or cloud telemetry pipelines.
- **Local Credential Protection:** Accountability Partner passcodes are hashed locally with salted PBKDF2-HMAC-SHA256 and brute-force rate-limited (5 attempts / 15-minute lockout).
- **Backup Hardening:** Android cloud/ADB backup is disabled (`android:allowBackup="false"`) so local partner locks and filters cannot be trivially extracted or overwritten.
- **Signed Releases:** Official APKs published on GitHub Releases are signed with a private release keystore managed exclusively outside the repository.
