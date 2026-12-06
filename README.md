# NEXA — Hybrid personal productivity and private finance

NEXA combines the existing React/Firebase productivity workspace with a native Android finance module.

## Android app

The `android/` folder is a self-contained Kotlin/Compose/Room project. Install the debug APK built by the **NEXA Android debug build** GitHub Actions workflow, or build locally using Android Studio, JDK 17, Android SDK 35, and Gradle 8.9. See [Android build and privacy instructions](android/README.md).

- **Workspace:** opens this project's existing HTTPS deployment in a browser Custom Tab so Firebase login, Google sign-in, calendar, goals, tasks, learning, workout, reminders, AI insights and the original manual online budget remain available with the existing account.
- **Private finance:** runs inside the Android package with local-only SMS import and detection for Ethiopian banks and wallets. No network permission, Firebase SDK, JavaScript bridge or financial-data transfer. SMS records are not synchronized to the existing online budget. Users may manually enter separate budget amounts online as before.
- **Navigation:** Android launches the existing workspace, and its Budget tab, spending shortcut and Quick Add transaction command open native finance directly. Back returns to the workspace. A regular desktop/web visit retains the legacy online manual budget. The link contains no account, token or transaction parameters. The workspace uses a system browser rather than an embedded WebView to support Google sign-in.
- **Design:** native Budget follows NEXA's dark violet design, with the existing NEXA icon and wordmark and bundled bank identification logos. Unknown/custom institutions get initials.

If the website is unavailable or the Android browser is offline, private finance remains available. SMS permissions are Android-restricted and require the user and installer to grant them. There is no automatic cloud migration of old financial records.

## Web development

Run `npm ci` then `npm run build` or `npm run dev` from the repository root.

---

## React + TypeScript + Vite tooling

This template provides a minimal setup to get React working in Vite with HMR and some Oxlint rules.

Currently, two official plugins are available:

- [@vitejs/plugin-react](https://github.com/vitejs/vite-plugin-react/blob/main/packages/plugin-react) uses [Oxc](https://oxc.rs)
- [@vitejs/plugin-react-swc](https://github.com/vitejs/vite-plugin-react/blob/main/packages/plugin-react-swc) uses [SWC](https://swc.rs/)

## React Compiler

The React Compiler is not enabled on this template because of its impact on dev & build performances. To add it, see [this documentation](https://react.dev/learn/react-compiler/installation).

## Expanding the Oxlint configuration

If you are developing a production application, we recommend enabling type-aware lint rules by installing `oxlint-tsgolint` and editing `.oxlintrc.json`:

```json
{
  "$schema": "./node_modules/oxlint/configuration_schema.json",
  "plugins": ["react", "typescript", "oxc"],
  "options": {
    "typeAware": true
  },
  "rules": {
    "react/rules-of-hooks": "error",
    "react/only-export-components": ["warn", { "allowConstantExport": true }]
  }
}
```

See the [Oxlint rules documentation](https://oxc.rs/docs/guide/usage/linter/rules) for the full list of rules and categories.
