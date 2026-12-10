# Rutitas PUSH-001.3 — JUnit P1 synthetic candidate

This ZIP contains a minimal **test-only patch**, not app implementation.
Base: Android `472f075` / experimental branch `feature/android-push001-simulated`.

## Install in Windows PowerShell

From `C:\Users\America Cristal\Downloads\Rutitas_PUSH001_Android`:

```powershell
Expand-Archive -LiteralPath "$env:USERPROFILE\Downloads\Rutitas_PUSH001_P1_JUnit_Android.zip" -DestinationPath . -Force
cd android
.\gradlew.bat :app:testDebugUnitTest --tests "mx.edu.uttt.rutitas.push001.PushP1VectorTest" --no-daemon
```

No Firebase, Azure, Keystore, or network calls. No app business implementation.
Contains 24 tests (original baseline, candidate signature, 16 individual field tamper tests, 6 encoding/key/signature negative tests). **These tests are NOT_RUN until executed in your own Android checkout.**

Source contract SHA-256: 4e743c4327c8042e700e6407f2f9e39fee636b0f4ff1585804eb425a860abdc3
Original transcript SHA-256: 9319634b96b6b4552d6f34b93cc398b61fefa4fb15ea2a6a6a19cc1dd178040b
Candidate transcript SHA-256: 91638e128d963556b76dc9bfc4757106514d7bb367c084fcc28499fae24ffd83

Evidence expected on success: `android/app/build/test-results/testDebugUnitTest/TEST-mx.edu.uttt.rutitas.push001.PushP1VectorTest.xml`.

Scope: byte-for-byte reconstruction, DER signature verification, 16 field tamper rejections, wrong key, raw signature, changed signature, BOM, CRLF, and trailing LF. Does **not** test runtime Keystore, atomic tickets, idempotency, offline logout, or FCM.
Do not merge to main or claim production ratification.
