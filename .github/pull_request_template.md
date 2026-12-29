## What and why

<!-- What does this change, and why? Link the issue it fixes (e.g. "Fixes #12"). -->

## How I tested it

<!-- Which phones and Android versions? Which scenarios from docs/TESTING.md, if any? -->

## Screenshots

<!-- For UI changes: before and after, light and dark theme. Delete this section otherwise. -->

## Checklist

- [ ] `./gradlew spotlessApply` run; `./gradlew spotlessCheck` passes
- [ ] Unit tests pass (`./gradlew :app:testDebugUnitTest`); new behavior has tests
- [ ] Instrumented tests pass, if storage, networking or pairing changed (`./gradlew :app:connectedDebugAndroidTest`)
- [ ] A release build works (`./gradlew :app:assembleRelease`), if dependencies or reflection-based code changed
- [ ] User-visible text is in `strings.xml`
- [ ] No Room schema change, or a migration is included
- [ ] New permissions are explained here and in CONTRIBUTING.md
- [ ] README (for users) or CONTRIBUTING (for developers) updated if behavior or setup changed
