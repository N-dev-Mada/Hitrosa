# Security Summary

**Reviewed Files**: 22
**Issues Resolved**: 6

### Issues Resolved
| Area | File | Line | What Was Happening | Impact | Status | How It Was Fixed |
|---|---|---|---|---|---|---|
| PIN Authentication Bypass & Cold-Start Flash | `app/src/main/java/com/example/MainActivity.kt`, `app/src/main/java/com/example/ui/screens/AuthScreen.kt`, `app/src/main/java/com/example/ui/viewmodel/CarnetViewModel.kt` | 62 | `isSecurityPinEnabled` and `securityPin` loaded asynchronously from DataStore in separate flows with unconfigured default values (`false`, `""`), allowing `HomeScreen` to flash on startup or `AuthScreen` to display a skip button before the saved PIN loaded. | Critical | Fixed | Replaced separate flows with a single atomic `securityPreferences` state (`null` while loading) that keeps a neutral lock/splash surface until preferences finish loading, keyed `AuthScreen` setup state on `isPinConfigured`, and hid the skip button whenever a PIN is configured. |
| Plaintext PIN Storage & Exposure in UI State | `app/src/main/java/com/example/data/repository/UserPreferencesRepository.kt`, `app/src/main/java/com/example/data/crypto/CryptoSecurity.kt`, `app/src/main/java/com/example/ui/screens/AuthScreen.kt` | 133 | The 4-digit security PIN was stored in plaintext in DataStore and passed directly into `AuthScreen` as `savedPin`. | High | Fixed | Hashed PINs using salted SHA-256 (`CryptoSecurity.hashPin`), migrated legacy 4-digit PINs transparently upon verification, and replaced `savedPin` in UI with a `onVerifyPin` callback. |
| Unencrypted Device/Cloud Backup of Financial Records | `app/src/main/AndroidManifest.xml` | 10 | `android:allowBackup="true"` permitted automatic Android backup extraction of the local Room database, DataStore preferences, and stored client/signature images. | High | Fixed | Set `android:allowBackup="false"` in `AndroidManifest.xml` to keep the financial ledger strictly local to the device. |
| Unchecked Runtime Camera Permission | `app/src/main/java/com/example/ui/screens/NewCreditScreen.kt`, `app/src/main/java/com/example/ui/components/NewClientDialog.kt` | 570 | Launching `TakePicturePreview` while `CAMERA` was declared in `AndroidManifest.xml` without requesting runtime permission threw `SecurityException` on Android 6.0+ when camera access was not yet granted. | High | Fixed | Added `ContextCompat.checkSelfPermission` and `ActivityResultContracts.RequestPermission()` checks before launching camera capture, with clear feedback if denied. |
| Client Overwrite Triggering Cascade Ledger Deletion | `app/src/main/java/com/example/data/dao/ClientDao.kt` | 16 | `@Insert(onConflict = OnConflictStrategy.REPLACE)` deletes and reinserts a colliding `Client` row, which could trigger `ON DELETE CASCADE` on `transactions` or collide with `prevent_transaction_delete` triggers. | Medium | Fixed | Changed `insertClient` conflict strategy to `OnConflictStrategy.ABORT` and surfaced insertion failures via `onError` callbacks. |
| Zero-Debt Phantom Repayments & Orphaned Purge State | `app/src/main/java/com/example/data/repository/LedgerRepository.kt` | 202 | `recordPaymentTransaction` allowed recording a `REMBOURSEMENT` when `soldeAvant == 0L`, and `clearAllData` dropped `prevent_items_delete` without recreating it or deleting `signatures` / `clients` media directories. | Medium | Fixed | Added `require(montantPaye > 0L)` and `check(soldeAvant > 0L)` guards, clamped `acompteVerse` to `[0, grandTotal]`, and updated `clearAllData` to re-arm all 4 triggers and clean local media files (preserving `shop_logo_*`). |

### Safeguards Verified
| Area | File | How It's Protected |
|---|---|---|
| SQLite Query Parameterization | `app/src/main/java/com/example/data/dao/ClientDao.kt`, `app/src/main/java/com/example/data/dao/TransactionDao.kt` | All Room DAO queries and inserts use bound parameters, preventing SQL injection via names, residences, notes, or search filters. |
| Append-Only Database Immutability | `app/src/main/java/com/example/data/db/AppDatabase.kt` | Four SQLite `BEFORE UPDATE` / `BEFORE DELETE` triggers block modifications or deletions across `transactions` and `transaction_items`, backed by chronological SHA-256 chain validation in `CryptoSecurity.verifyChain`. |
| Photo & Media Access Scope | `app/src/main/java/com/example/ui/screens/NewCreditScreen.kt`, `app/src/main/java/com/example/ui/screens/SettingsScreen.kt` | Gallery selection uses the zero-permission Android Photo Picker (`PickVisualMedia`), and exported backups are shared via a scoped non-exported `FileProvider` with `FLAG_GRANT_READ_URI_PERMISSION`. |
| API Keys & Secrets | `.env.example`, `app/build.gradle.kts` | No hardcoded third-party API keys, tokens, or credentials exist in application source code or resources; `.env.example` contains only empty placeholders. |

## PoC Verification

### PIN Lock Bypass & Plaintext Storage

#### Summary
| Field | Value |
|---|---|
| Issue Type | Authentication Bypass / Plaintext Credential Storage |
| Impact | Critical |
| Affected File | `app/src/main/java/com/example/MainActivity.kt:62` |
| Test Scenario | Cold-starting the app with a configured PIN (`"1234"`), clicking wrong digits `"9999"`, checking that `"Configurer plus tard (Passer)"` is absent when `isPinConfigured = true`, and inspecting stored DataStore preferences. |

#### How It Was Fixed
Preferences now emit atomically through `UserPreferencesRepository.securityPreferences` as a `SecurityPreferences?` state starting at `null`. `MainActivity` displays a neutral dark lock surface until preferences finish loading, hashes stored PINs with salted SHA-256 (`CryptoSecurity.hashPin`), and passes `onVerifyPin` instead of the raw PIN to `AuthScreen`.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | `UserPreferencesRepository.setSecurityPin("2468")` saves a 64-character SHA-256 digest in `KEY_SECURITY_PIN_HASH` and removes `KEY_SECURITY_PIN`. | Plaintext PIN removed from disk |
| 2 | `CarnetApp` waits on `securityPreferences` (`prefs == null`) before switching between `AuthScreen` and `HomeScreen`. | No unauthenticated home flash |
| 3 | `AuthScreen(isPinConfigured = true, ...)` runs `remember(isPinConfigured) { mutableStateOf(!isPinConfigured) }` and omits `auth_skip_button`; entering `"9999"` calls `onVerifyPin("9999")` -> `false` and shows `"Code PIN incorrect"`. | **Handled Safely** |

### SQL Injection & Append-Only Ledger Tampering

#### Summary
| Field | Value |
|---|---|
| Issue Type | Query Injection / Database Integrity Tampering |
| Impact | High |
| Affected File | `app/src/main/java/com/example/data/db/AppDatabase.kt:71` |
| Test Scenario | Inserting client records containing `' OR '1'='1` and `Robert'); DROP TABLE transactions; --` and executing direct SQL `UPDATE`/`DELETE` statements against `transactions` and `transaction_items`. |

#### How It Was Fixed
Room DAO methods bind all user strings safely as SQLite parameters, and `AppDatabase` installs four `BEFORE UPDATE` / `BEFORE DELETE` triggers that raise a SQLite exception on any mutation attempt against `transactions` or `transaction_items` (including after `clearAllData` resets).

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | User string `"Robert'); DROP TABLE transactions; -- 🇲🇬"` enters `ClientDao.insertClient(client)` via Room parameter binding. | Stored verbatim without SQL execution |
| 2 | Direct `UPDATE transactions SET grand_total = 1` or `DELETE FROM transaction_items` hits `prevent_transaction_update` / `prevent_items_delete` trigger in SQLite. | Raises `SQLiteException` (`SÉCURITÉ`) |
| 3 | `CryptoSecurity.verifyChain` re-evaluates all chronological hashes and confirms `isChainValid == true`. | **Handled Safely** |
