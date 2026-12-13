
![](session-07-assets/session-07.pdf-0001-00.png)



![](session-07-assets/session-07.pdf-0001-01.png)


**A N D R O I D M O B I L E P R O G R A M M I N G** 

# **Session 7: Testing, performance and release** 

Bang Nguyen · Senior Solution Architect · FPT Software 

<!-- End of page 1 -->

---

**R E V I E W** 


![](session-07-assets/session-07.pdf-0002-01.png)



![](session-07-assets/session-07.pdf-0002-02.png)


# **Review** 

Session 6 recap · Questions on the reading · Today's plan 

2 

<!-- End of page 2 -->

---

**R E V I E W** 

## **Session 6 recap** 

Runtime permissions: request, explain, handle denial 

Maps SDK: location messages on a map 

Token encrypted with a Keystore key 


![](session-07-assets/session-07.pdf-0003-05.png)


Fused location: accuracy versus battery 

Photo picker and CameraX for photo messages 

OWASP Mobile Top 10 as a checklist 

3 

Android Mobile Programming  ·  Session 7 

<!-- End of page 3 -->

---

**P A R T 1** 


![](session-07-assets/session-07.pdf-0004-01.png)



![](session-07-assets/session-07.pdf-0004-02.png)


**Testing Android apps** Test pyramid · Test doubles · JUnit, Mockito, LiveData tests Room DAO tests · Espresso · Testing tools 

**01** 

4 

<!-- End of page 4 -->

---

**L E C T U R E 1** 

## **The test pyramid on Android** 

Many local unit tests: JVM, milliseconds each Some integration tests: Room, navigation, real components 

Few UI tests: Espresso on a device, seconds each Local tests live in src/test Instrumented tests live in src/androidTest 


![](session-07-assets/session-07.pdf-0005-04.png)



![](session-07-assets/session-07.pdf-0005-05.png)


5 

Android Mobile Programming  ·  Session 7 

<!-- End of page 5 -->

---

**L E C T U R E 1** 

## **Test doubles: stub, mock, fake, spy** 


![](session-07-assets/session-07.pdf-0006-02.png)


|**Double**|**What it does**|**Calculator example**|
|---|---|---|
|Stub|Returns canned answers|HistoryRepositorythat always returns two entries|
|Mock|Records calls so you can verify them|Checkadd("2+3", "5")was called once|
|Fake|Working light implementation|In-memoryFakeHistoryRepository|
|Spy|Wraps a real object, records calls|spy(new FakeHistoryRepository()), countadd<br>calls|



#### Prefer fakes for repositories; use mocks to check interactions 

6 

Android Mobile Programming  ·  Session 7 

<!-- End of page 6 -->

---

**L E C T U R E 1** 

## **The first unit test: ExpressionEvaluator** 


![](session-07-assets/session-07.pdf-0007-02.png)


Pure Java: no Android, no threads, no doubles 

public class ExpressionEvaluatorTest { private final ExpressionEvaluator evaluator = new ExpressionEvaluator(); 

java 

A string in, a value or an error out 

Runs on the JVM in milliseconds 

@Test public void multiplicationBindsTighterThanAddition() { assertEquals( 

new EvaluationResult.Success(14.0), evaluator.evaluate("2+3×4")); 

} 

@Test public void divisionByZero() { assertEquals( 

new EvaluationResult.Failure(CalcError.DIVISION_BY_ZERO), evaluator.evaluate("5÷0")); 

} 

} 

7 

Android Mobile Programming  ·  Session 7 

<!-- End of page 7 -->

---

**L E C T U R E 1** 

## **Testing CalculatorViewModel** 


![](session-07-assets/session-07.pdf-0008-02.png)


FakeHistoryRepository takes the place of Room InstantTaskExecutorRule runs LiveData on the test thread 

@Rule public InstantTaskExecutorRule rule = new InstantTaskExecutorRule(); private final FakeHistoryRepository history = new FakeHistoryRepository(); private final CalculatorViewModel viewModel = new CalculatorViewModel( new SavedStateHandle(), history, Runnable::run); 

java 

Runnable::run runs the background save at once 

In Kotlin: MainDispatcherRule and runTest from kotlinxcoroutines-test 

@Test public void equalsSavesTheCalculation() throws Exception { type("2+3×4="); assertEquals("14", state().getResult()); assertEquals("2+3×4", history.saved().get(0).getExpression()); } 

@Test public void aFailedEqualsSavesNothing() { type("5÷0="); assertTrue(history.saved().isEmpty()); } 

8 

Android Mobile Programming  ·  Session 7 

<!-- End of page 8 -->

---

**L E C T U R E 1** 

## **Mocks with Mockito** 

when(...).thenReturn(...) stubs a call verify checks the interaction happened spy wraps a real object In Kotlin: MockK, with every, coEvery and coVerify 


![](session-07-assets/session-07.pdf-0009-03.png)


java 

@Test public void equalsAddsOneEntryToHistory() { HistoryRepository history = mock(HistoryRepository.class); when(history.observeHistory()) .thenReturn(new MutableLiveData<>(new ArrayList<>())); CalculatorViewModel vm = new CalculatorViewModel( new SavedStateHandle(), history, Runnable::run); vm.onDigit('2'); vm.onOperator('+'); vm.onDigit('3'); vm.onEquals(); verify(history, times(1)).add("2+3", "5"); } _// A spy: the real fake runs, Mockito records the calls_ FakeHistoryRepository spy = spy(new FakeHistoryRepository()); 

9 

Android Mobile Programming  ·  Session 7 

<!-- End of page 9 -->

---

**L E C T U R E 1** 

## **Testing CalculationDao with in-memory Room** 


![](session-07-assets/session-07.pdf-0010-02.png)


Instrumented test in src/androidTest In-memory database: fresh and empty per test Tests your SQL, not Room itself 

@RunWith(AndroidJUnit4.class) public class CalculationDaoTest { @Rule public InstantTaskExecutorRule rule = new InstantTaskExecutorRule(); private CalculatorDatabase db; private CalculationDao dao; @Before public void setUp() { db = Room.inMemoryDatabaseBuilder( getApplicationContext(), CalculatorDatabase.class) .allowMainThreadQueries().build(); dao = db.calculationDao(); } @After public void tearDown() { db.close(); } @Test public void newestCalculationComesFirst() throws Exception { dao.insert(calculation("1+1", "2", 1_000)); dao.insert(calculation("2+2", "4", 2_000)); List<Calculation> rows = getOrAwaitValue(dao.observeAll()); assertEquals("4", rows.get(0).getResult()); assertEquals("2", rows.get(1).getResult()); 

java 

} 

} 

10 

Android Mobile Programming  ·  Session 7 

<!-- End of page 10 -->

---

**L E C T U R E 1** 

## **UI tests with Espresso** 

onView finds, perform acts, check asserts Waits for the main thread to be idle 

Disable animations on test devices 


![](session-07-assets/session-07.pdf-0011-04.png)


java 

@RunWith(AndroidJUnit4.class) public class CalculatorScreenTest { @Rule public ActivityScenarioRule<MainActivity> activityRule = new ActivityScenarioRule<>(MainActivity.class); @Test 

public void twoPlusThreeShowsFive() { onView(withId(R.id.button2)).perform(click()); onView(withId(R.id.buttonPlus)).perform(click()); onView(withId(R.id.button3)).perform(click()); onView(withId(R.id.buttonEquals)).perform(click()); onView(withId(R.id.resultText)) .check(matches(withText("5"))); 

} 

} 

11 

Android Mobile Programming  ·  Session 7 

<!-- End of page 11 -->

---

**L E C T U R E 1** 

## **Automated mobile testing tools** 


![](session-07-assets/session-07.pdf-0012-02.png)


|**Tool**|**Runs on**|**Best for**|
|---|---|---|
|Robolectric|JVM, simulated framework|Framework code without a device|
|UI Automator|Device|Other apps, system UI, permission dialogs|
|Appium|Device, via WebDriver|Black-box, cross-platform suites|
|Maestro|Device, YAML flows|Quick end-to-end user journeys|
|Firebase Test Lab|Google's device farm|Many real devices and API levels|
|Gradle managed devices|Emulators run by Gradle|Repeatable instrumented runs in CI|



12 

Android Mobile Programming  ·  Session 7 

<!-- End of page 12 -->

---


![](session-07-assets/session-07.pdf-0013-00.png)



![](session-07-assets/session-07.pdf-0013-01.png)


**A N D R O I D M O B I L E P R O G R A M M I N G** 

**Break: 10 minutes** 

<!-- End of page 13 -->

---


![](session-07-assets/session-07.pdf-0014-00.png)



![](session-07-assets/session-07.pdf-0014-01.png)


**P A R T 2** 

**Performance, quality and release** ANRs, StrictMode, leaks, profilers · Lint and code review Build types, R8, signing, App Bundles · Play Console, CI · Compose 

**02** 

14 

<!-- End of page 14 -->

---

**L E C T U R E 2** 

## **ANRs: keep the main thread free** 


![](session-07-assets/session-07.pdf-0015-02.png)


Main thread draws frames and handles input 

No response to input in 5 seconds: ANR dialog 

Causes: disk, network or heavy work on main 

Fix: run the work on a background executor 

Play tracks ANR rate in Android vitals 


![](session-07-assets/session-07.pdf-0015-08.png)


15 

Android Mobile Programming  ·  Session 7 

<!-- End of page 15 -->

---

**L E C T U R E 2** 

## **StrictMode and memory leaks** 


![](session-07-assets/session-07.pdf-0016-02.png)


StrictMode logs main-thread disk and network use LeakCanary reports leaked activities and fragments Debug builds only 

public class CalculatorApplication extends Application { @Override public void onCreate() { super.onCreate(); if (BuildConfig.DEBUG) { StrictMode.setThreadPolicy( new StrictMode.ThreadPolicy.Builder() .detectDiskReads().detectDiskWrites() .detectNetwork() .penaltyLog().build()); StrictMode.setVmPolicy( new StrictMode.VmPolicy.Builder() .detectActivityLeaks() .detectLeakedClosableObjects() .penaltyLog().build()); } 

java 

} 

} 

16 

Android Mobile Programming  ·  Session 7 

<!-- End of page 16 -->

---

**L E C T U R E 2** 

## **Profilers, battery and network** 

**Android Studio profilers** 

CPU: method traces, slow frames 

Memory: allocations and heap dumps Network Inspector: every request and response Profile a profileable release build 


![](session-07-assets/session-07.pdf-0017-05.png)


**Battery and network efficiency** 

Batch work with WorkManager constraints Cache in Room; avoid repeated downloads Paginate and compress responses Respect Doze; avoid wake locks 

17 

Android Mobile Programming  ·  Session 7 

<!-- End of page 17 -->

---

**L E C T U R E 2** 

## **Lint, static analysis and code review** 

Android Lint: ./gradlew lint, HTML report in build/reports 

Baseline file for old warnings; fail the build on new ones 


![](session-07-assets/session-07.pdf-0018-04.png)


Checks correctness, security, performance, accessibility, i18n 

Checkstyle or PMD for Java style and smells 

Reviewers read logic; tools catch the routine issues 

18 

Android Mobile Programming  ·  Session 7 

<!-- End of page 18 -->

---

**L E C T U R E 2** 

## **Build types and product flavours** 


![](session-07-assets/session-07.pdf-0019-02.png)


Build type: how it is built (debug, release) 

Flavour: which version (basic, scientific) 

Variants: basicDebug, scientificRelease and so on 

android { buildTypes { debug { applicationIdSuffix = ".debug" } release { isMinifyEnabled = true isShrinkResources = true proguardFiles( getDefaultProguardFile( "proguard-android-optimize.txt"), "proguard-rules.pro") } } flavorDimensions += "edition" productFlavors { create("basic") { dimension = "edition" } create("scientific") { dimension = "edition" } } } 

kotlin 

19 

Android Mobile Programming  ·  Session 7 

<!-- End of page 19 -->

---

**L E C T U R E 2** 

## **R8: shrink, optimise, obfuscate** 

### **What R8 does** 

Removes unused classes and methods Optimises and inlines code 

Renames classes to short names 

Removes unused resources with isShrinkResources 


![](session-07-assets/session-07.pdf-0020-06.png)


### **What can break** 

Code reached only through reflection Fix with -keep rules in proguardrules.pro Keep mapping.txt to read crash traces Always test the release build 

20 

Android Mobile Programming  ·  Session 7 

<!-- End of page 20 -->

---

**L E C T U R E 2** 

## **App signing** 


![](session-07-assets/session-07.pdf-0021-02.png)


Every APK must be signed to install 

Debug key is automatic; release key is yours 

Play App Signing: Google holds the app signing key 

You keep the upload key in a keystore 

Never commit the keystore or its passwords 


![](session-07-assets/session-07.pdf-0021-08.png)


21 

Android Mobile Programming  ·  Session 7 

<!-- End of page 21 -->

---

**L E C T U R E 2** 

## **APK versus Android App Bundle** 


![](session-07-assets/session-07.pdf-0022-02.png)


|**Aspect**|**APK**|**App Bundle (AAB)**|
|---|---|---|
|Purpose|Installs on a device|Upload format for stores|
|Contents|Everything for every device|Split by ABI, density, language|
|Download size|Larger|Smaller per device|
|Google Play|Not accepted for new apps|Required since 2021|
|Local install|adb install|Throughbundletool|



22 

Android Mobile Programming  ·  Session 7 

<!-- End of page 22 -->

---

**L E C T U R E 2** 

## **Versioning** 

versionCode: integer, must increase with every upload 

Semantic versioning: major.minor.patch 


![](session-07-assets/session-07.pdf-0023-04.png)


versionName: text users see, such as 1.2.0 

Tag each release in Git: v1.2.0 

Play also enforces a minimum targetSdk each year 

23 

Android Mobile Programming  ·  Session 7 

<!-- End of page 23 -->

---

**L E C T U R E 2** 

## **Google Play Console and testing tracks** 


![](session-07-assets/session-07.pdf-0024-02.png)


Internal: up to 100 testers, available in minutes 

Closed: invited testers or groups 

Open: anyone can join from the Play listing Production with staged rollout 

Listing: icon, screenshots, privacy policy, Data safety 


![](session-07-assets/session-07.pdf-0024-07.png)


24 

Android Mobile Programming  ·  Session 7 

<!-- End of page 24 -->

---

**L E C T U R E 2** 

## **Continuous integration for Android** 


![](session-07-assets/session-07.pdf-0025-02.png)


Runs on every push and pull request 

Same Gradle commands as on your laptop 

Unit tests and Lint first: fast feedback 

Signing secrets stored in the CI system 

Keeps reports and build artifacts 


![](session-07-assets/session-07.pdf-0025-08.png)


25 

Android Mobile Programming  ·  Session 7 

<!-- End of page 25 -->

---

**L E C T U R E 2** 

## **Looking ahead: Jetpack Compose** 


![](session-07-assets/session-07.pdf-0026-02.png)


Views: XML plus binding, update views imperatively Compose: Kotlin functions describe UI from state 

Compose requires Kotlin: the next step for the Kotlin option ViewModel, Room, Retrofit and tests stay the same 

kotlin 

@Composable fun CalculatorDisplay(state: CalculatorUiState) { Column( modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.End, ) { Text( text = state.expression, style = MaterialTheme.typography.headlineMedium, ) Text( text = state.result, style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, ) } } 

26 

Android Mobile Programming  ·  Session 7 

<!-- End of page 26 -->

---

**L E C T U R E 2** 

## **Quiz: check your understanding** 

Q1. An in-memory repository backed by a MutableLiveData is a...? 

- Q3. "Recalculate history" freezes 6 seconds, then ANR. Cause? 

Q5. Release crashes with ClassNotFoundException; debug works. Why? 


![](session-07-assets/session-07.pdf-0027-05.png)


- Q2. Why does setValue fail in a local test? 

- Q4. You upload a fix with the same versionCode. Result? 

Answer on paper first; ungraded, for selfassessment 

27 

Android Mobile Programming  ·  Session 7 

<!-- End of page 27 -->

---


![](session-07-assets/session-07.pdf-0028-00.png)



![](session-07-assets/session-07.pdf-0028-01.png)


**P A R T 3** 

# **Calculator demos and exercise** 

Demo 1: testing the Calculator · Demo 2: a signed release · Calculator code Exercise: tests and a release build for Food Review Chat app samples: the testing technique, no Food Review code 

**03** 

28 

<!-- End of page 28 -->

---

**E X E R C I S E** 

## **Demo 1: testing the Calculator** 

- Run ExpressionEvaluatorTest on the JVM 

- Break the evaluator and watch a test fail 

- Run CalculatorViewModelTest with the fake and Mockito 

- Run CalculationDaoTest and the Espresso test on the emulator 

- Read the HTML test reports in build/reports 


![](session-07-assets/session-07.pdf-0029-07.png)



![](session-07-assets/session-07.pdf-0029-08.png)


29 

Android Mobile Programming  ·  Session 7 

<!-- End of page 29 -->

---

**E X E R C I S E** 

## **Calculator code: test dependencies** 


![](session-07-assets/session-07.pdf-0030-02.png)


In app/build.gradle.kts; versions in libs.versions.toml 

dependencies { testImplementation(libs.junit) testImplementation(libs.androidx.arch.core.testing) testImplementation(libs.mockito.core) 

kotlin 

test: runs on the JVM; androidTest: on a device 

LeakCanary goes into debug builds only 

androidTestImplementation(libs.androidx.test.ext.junit) androidTestImplementation(libs.androidx.test.runner) androidTestImplementation(libs.androidx.room.testing) androidTestImplementation(libs.androidx.arch.core.testing) androidTestImplementation(libs.androidx.espresso.core) 

debugImplementation(libs.leakcanary.android) } 

30 

Android Mobile Programming  ·  Session 7 

<!-- End of page 30 -->

---

**E X E R C I S E** 

## **Calculator code: FakeHistoryRepository** 

In app/src/test/.../testing/; implements HistoryRepository 

public class FakeHistoryRepository implements HistoryRepository { private final MutableLiveData<List<Calculation>> history = new MutableLiveData<>(new ArrayList<>()); @NonNull public List<Calculation> saved() { return history.getValue(); } @NonNull @Override public LiveData<List<Calculation>> observeHistory() { return history; } @Override public void add(@NonNull String expression, @NonNull String result) { List<Calculation> next = new ArrayList<>(); next.add(new Calculation(saved().size() + 1L, expression, result, Instant.EPOCH)); next.addAll(saved()); history.postValue(next); } @Override public void clear() { history.postValue(new ArrayList<>()); } } 

Keeps the history in a MutableLiveData, not in Room saved() lets the test read what the ViewModel stored 


![](session-07-assets/session-07.pdf-0031-05.png)


java 

31 

Android Mobile Programming  ·  Session 7 

<!-- End of page 31 -->

---

**E X E R C I S E** 

## **Demo 2: a signed release of the Calculator** 


![](session-07-assets/session-07.pdf-0032-02.png)


Run Lint and fix one warning 

Slow = on the main thread: StrictMode, profiler, fix 

LeakCanary on a leaking HistoryFragment 

Build scientificRelease with R8 and compare sizes 

Sign with the upload keystore 

Inspect the AAB and mapping.txt 

32 

Android Mobile Programming  ·  Session 7 

<!-- End of page 32 -->

---

**E X E R C I S E** 

## **Calculator code: release signing** 


![](session-07-assets/session-07.pdf-0033-02.png)


In app/build.gradle.kts, next to slide 19's build types Passwords come from ~/.gradle/gradle.properti es 

buildConfig = true for StrictMode's BuildConfig.DEBUG 

kotlin 

fun prop(name: String) = providers.gradleProperty(name).get() 

android { buildFeatures { viewBinding = true; buildConfig = true } signingConfigs { 

create("release") { storeFile = file(prop("CALC_KEYSTORE")) storePassword = prop("CALC_STORE_PASSWORD") keyAlias = prop("CALC_KEY_ALIAS") keyPassword = prop("CALC_KEY_PASSWORD") } } buildTypes { release { signingConfig = signingConfigs.getByName("release") } } 

} 

33 

Android Mobile Programming  ·  Session 7 

<!-- End of page 33 -->

---

**E X E R C I S E** 

## **Task and starter project** 

### **Core task** 

JUnit tests for RestaurantListViewModel with a fake repository 

One Espresso test: open list, tap item, check detail 

Run Android Lint and fix its warnings 


![](session-07-assets/session-07.pdf-0034-06.png)


### **Starter project** 

The provided Food Review project on the LMS 

Test dependencies already in the version catalog 

Add Espresso core and contrib to androidTest 

34 

Android Mobile Programming  ·  Session 7 

<!-- End of page 34 -->

---

**E X E R C I S E** 

## **Stretch: a signed release App Bundle** 


![](session-07-assets/session-07.pdf-0035-02.png)


Create an upload keystore with keytool Enable R8 and add a signingConfigs block Build, install with bundletool, test the app 

bash 

keytool -genkeypair -v -keystore ~/keys/food-review-upload.jks \ -alias upload -keyalg RSA -keysize 2048 -validity 10000 

- _# passwords go in ~/.gradle/gradle.properties, not in Git_ ./gradlew bundleRelease ls app/build/outputs/bundle/release/ 

35 

Android Mobile Programming  ·  Session 7 

<!-- End of page 35 -->

---

**E X E R C I S E** 

## **Chat app sample: testing a list ViewModel with a fake** 


![](session-07-assets/session-07.pdf-0036-02.png)


Illustrative code, written for this slide 

The fake feeds the ViewModel through MutableLiveData Observe the state first, then act, then assert 

java 

class FakeConversationSource implements ConversationSource { final MutableLiveData<List<Conversation>> data = new MutableLiveData<>(new ArrayList<>()); public LiveData<List<Conversation>> observeAll() { return data; } } 

@Rule public InstantTaskExecutorRule rule = new InstantTaskExecutorRule(); private final FakeConversationSource source = new FakeConversationSource(); 

@Test public void unreadFilterHidesReadConversations() { InboxViewModel vm = new InboxViewModel(source); vm.getVisible().observeForever(list -> { }); source.data.setValue(List.of(read("Lan"), unread("Minh"))); vm.setUnreadOnly(true); assertEquals(1, vm.getVisible().getValue().size()); } 

36 

Android Mobile Programming  ·  Session 7 

<!-- End of page 36 -->

---

**E X E R C I S E** 

## **Chat app sample: an Espresso test from list to detail** 


![](session-07-assets/session-07.pdf-0037-02.png)


Illustrative code, written for this slide 

Tap a row with RecyclerViewActions from espresso-contrib Known local data, never the network or random values 

java 

@RunWith(AndroidJUnit4.class) public class InboxToChatTest { @Rule public ActivityScenarioRule<MainActivity> rule = new ActivityScenarioRule<>(MainActivity.class); @Test public void tappingAConversationOpensItsChat() { _// test data loaded locally: "Lan" is the first row_ onView(withId(R.id.conversation_list)).perform( RecyclerViewActions.actionOnItemAtPosition( 0, click())); onView(withId(R.id.chat_title)) .check(matches(withText("Lan"))); } } 

37 

Android Mobile Programming  ·  Session 7 

<!-- End of page 37 -->

---

**E X E R C I S E** 

## **Acceptance checklist** 

At least two ViewModel tests pass with a fake repository 

Espresso test opens the list and checks the detail screen 


![](session-07-assets/session-07.pdf-0038-04.png)


InstantTaskExecutorRule used; no fixed Thread.sleep waits 

./gradlew testDebugUnitTest and connectedDebugAndroidTest pass 

Lint report has no warnings you can fix 

38 

Android Mobile Programming  ·  Session 7 

<!-- End of page 38 -->

---

**E X E R C I S E** 

## **Code review checklist** 

Test names say the behaviour, not the method 

Fakes are small and live in the test source set 

Espresso matches views by ID, not translated text 


![](session-07-assets/session-07.pdf-0039-05.png)


One behaviour per test; arrange, act, assert 

No real network, disk or sleep in local tests 

Release secrets kept out of Git 

39 

Android Mobile Programming  ·  Session 7 

<!-- End of page 39 -->

---

**E X E R C I S E** 

## **Chat app final project: due before Session 8** 


![](session-07-assets/session-07.pdf-0040-02.png)


|**Item**|**Detail**|
|---|---|
|Deadline|Announced on the LMS|
|Upload to LMS|Source with.git, Word report, screenshots, APK|
|Session 8|Two rooms, about 9 teams each|
|Each team|10 min: 6 demo, 4 individual Q&A|
|Live demo|Two devices exchanging messages, on the projector|
|Same day|Scores consolidated, final scores released|



40 

Android Mobile Programming  ·  Session 7 

<!-- End of page 40 -->

---

**E X E R C I S E** 

## **Summary and before Session 8** 

Many fast local tests, few UI tests; fakes first Release: R8, signing, App Bundle, rising versionCode 

Read: Fowler, "The Practical Test Pyramid" 


![](session-07-assets/session-07.pdf-0041-04.png)


Keep the main thread free; StrictMode and LeakCanary in debug 

Read: "Test apps on Android", "Prepare your app for release" 

Add tests and a signed build to the Chat app; rehearse the demo 

41 

Android Mobile Programming  ·  Session 7 

<!-- End of page 41 -->

---

