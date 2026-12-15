# Chat host lifecycle check

Run from the repository root with an emulator attached:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest '-PchatHostRunner=com.example.androidmessageapp.feature.chat.ChatHostTestRunner' '-Pandroid.testInstrumentationRunnerArguments.class=com.example.androidmessageapp.feature.chat.DeviceChatHostAndroidTest' --max-workers=2 --console=plain
```

The property adds this test source directory and replaces the instrumentation
Application with an isolated DeviceHost. Normal builds and instrumentation keep
the default runner and Application. No new dependencies are downloaded beyond
the existing test stack; all host and feature code is part of the same application module.

The check launches the real DeviceChatActivity through ChatRoute, recreates it,
stops/resumes it, and logs out through an in-memory SessionStore. It asserts draft
retention, independent visibility, a surviving peer surface, and Activity closure.
Repository and socket are explicit ChatDemo fakes. Credentials stay in memory.
This does not test a system notification bubble, backend traffic, or production
Application startup. The peer uses the BUBBLE contract with a synthetic lifecycle;
the real Activity uses the MAIN contract.

Reports: `app/build/reports/androidTests/connected/debug/`.
