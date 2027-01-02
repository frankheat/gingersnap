# Testing Gingersnap

## Local checks

Use JDK 21, the Android SDK for API 36 and the Gradle wrapper from the repository root.

```sh
./gradlew checkJavaFormat :app:testDebugUnitTest :app:lintDebug
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
```

The JVM suite includes socket, TLS, timeout and large transfer tests. Allow local connections and enough temporary disk space. NetworkProxyTest needs a local IPv4 interface. Http2ProxyTest and one NetworkProxyTest case use an HTTP/2-capable client at `/usr/bin/curl`. Check `/usr/bin/curl --version` for HTTP2. The allocation check in IntruderRunReliabilityTest needs thread allocation counters. Check skipped cases in `app/build/test-results/testDebugUnitTest/`. To repeat a run without reusing the previous result, run `./gradlew :app:testDebugUnitTest --rerun`.

Tests in `app/src/sharedTest` run on both runtimes. Count them once when reporting distinct methods.

## Android tests

Use a disposable emulator with synthetic data. Installation replaces the selected device’s debug app. Tests can change preferences, the clipboard, rotation, notifications, WebView data and project state. The isolation rule cannot roll back a process kill. Use a fresh snapshot after an interrupted run.

Choose the serial from `adb devices -l`. These examples use a POSIX shell and target only that serial.

```sh
export ANDROID_SERIAL=emulator-5554
app=io.frankheat.gingersnap
runner="${app}.test/androidx.test.runner.AndroidJUnitRunner"
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

run_test() {
    selection=$1
    shift
    adb shell am instrument -w -r -e class "$app.$selection" "$@" "$runner"
}

run_test IsolatedProjectRuleTest
run_test 'InlineMessageFlowTest#largeGzipIsFullyScrollableInlineInPrettyRawAndHex'
```

Run each cold start class in its own invocation so the first activity and Session initialization occur inside the test process.

```sh
run_test ProjectHomeStartupTest
run_test AppLockColdStartTest
```

For the remaining suite, first complete the HTTPS setup below. Exclude those two classes and the staged recovery workflow. Run on a phone-sized emulator first. Repeat layout tests on a tablet.

```sh
adb shell am instrument -w -r -e notClass "$app.ProjectHomeStartupTest,$app.AppLockColdStartTest,$app.UpgradeProcessRecoveryTest" "$runner" > android-results.log
grep '^INSTRUMENTATION_STATUS_CODE:' android-results.log | sort | uniq -c
tail -n 12 android-results.log
```

Check the final result for crashes and incomplete runs. In raw AndroidJUnitRunner output, status 1 starts a case, 0 passes, -1 or -2 reports an error or failure, -3 marks an ignored case and -4 indicates an unmet assumption. Inspect the preceding class, test and stack fields. The final `INSTRUMENTATION_CODE` is separate. A summary can count unmet assumptions as tests. Adding `-e log true` only lists cases and does not execute them.

### HTTPS on the disposable emulator

Http2FlowTest uses a loopback HTTPS server with a certificate issued by the test installation. Before running it, launch the debug app, open a synthetic project and export its public CA from Settings. In the emulator’s Android settings, open **Security & privacy → More security & privacy → Encryption & credentials → Install a certificate → CA certificate** and select that exported file. Check that the app reports **CA installed**. Installing a CA affects all apps that trust user certificates on that emulator. Use only a disposable instance and discard it after testing. Replacing the app with a fresh installation can change its CA.

### Device coverage

- Run `TabletAdaptiveLayoutTest` with both portrait and landscape natural orientations. Include 800 × 1200 dp and a larger tablet with room for two panes in both orientations. The rail depends on window dimensions, the message panes need 900 dp of usable width and History needs 1000 dp for two columns. Record the actual density, window size and any assumptions.
- Run RepeaterFloatingFlowTest on a compact window with message tabs. HistoryControlsFlowTest requires API 29 or later. PlatformBiometricCancellationTest requires API 30 or later.
- Record the WebView provider and version with `adb shell dumpsys webviewupdate`. Frame and cookie tests depend on provider capabilities. Use an idle download queue and avoid simulated battery overrides during notification tests.

### Optional checks

| Purpose | Command or prerequisite |
| --- | --- |
| Review images | `run_test MenuAppearanceFlowTest -e screenshots true` writes PNGs to the app cache. For example, `adb exec-out run-as "$app" cat cache/menu-rounded-light.png > menu-light.png`. Pixel and geometry assertions remain active without export. |
| Visual sweep | `run_test VisualConsistencyFlowTest -e visual_audit true` produces images and `geometry.txt` under `cache/visual-audit/`. This separate audit always captures its own evidence. |
| Storage scaling | `run_test 'HistoryClearPerformanceTest#storageScaling' -e clear_rows 1000`. Use 10000 or 50000 for larger runs. The separate 6000-response case needs about 147 MiB plus database space. |
| Real file chooser | `run_test 'BrowserTabsFlowTest#realFilePickerCancelsThenUploadsThroughHiddenInput' -e real_picker true` on API 29+ with a system file picker. |
| Real download | `run_test 'DownloadsFlowTest#publicPuttyDownloadFromWebViewIsSavedAsTheExactOriginalFile' -e real_download true` contacts the public PuTTY archive. Supply `-e fixture_sha DIGEST` for the optional SHA-256 check in lowercase hexadecimal. The inline gzip rendering regression runs locally without a download. |
| Saved Brotli capture | Seed a synthetic project with a captured Brotli CSS response. `run_test BrotliCaptureAuditTest -e captured_brotli true` searches saved captures across projects. |
| System authentication | Run one method from AppLockFlowTest or AppLockLifecycleAuditTest with `-e lock_auth true -e lock_auth_wait 30000` on a secured test device with a test biometric enrolled. The timeout is in milliseconds. Follow each `lock_auth_phase` status to accept, cancel or simulate the indicated fingerprint. |

## Staged upgrade and process recovery

Use a disposable emulator with a compatible baseline APK and matching instrumentation. The replacement must have the same app ID and signing key and an installable version code. Keep the same app data across all stages. Run the following helper in the shell configured above.

```sh
recovery_stage() {
    run_test "UpgradeProcessRecoveryTest#$1" -e recovery_audit true -e recovery_stage "$1"
}
```

1. On the baseline run `recovery_stage prepareCommittedFixtures`. Wait for `AUDIT_PREPARED` and a passing test.
2. Install the candidate app and its matching test APK using the two `adb install -r` commands above. Run `recovery_stage verifyAfterPackageReplacement` and check for `AUDIT_UPDATE_VERIFIED` and a pass.
3. Run `recovery_stage holdWritesUntilHostKillsProcess`. Only after `AUDIT_READY_FOR_KILL`, within 120 seconds, use a second terminal with the same test serial to run `adb -s "$ANDROID_SERIAL" shell am force-stop io.frankheat.gingersnap`. An interrupted instrumentation run is expected at this step.
4. Run `recovery_stage verifyAfterProcessDeathAndCleanup`. Require `AUDIT_DEATH_VERIFIED`, `AUDIT_CLEANUP_COMPLETE` and a passing result.
5. If interrupted, use `recovery_stage cleanupStagedAudit` while the test marker is still present. Restore the disposable snapshot if cleanup cannot finish.
