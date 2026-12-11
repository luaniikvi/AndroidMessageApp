
![](session-01-assets/session-01.pdf-0001-00.png)



![](session-01-assets/session-01.pdf-0001-01.png)


**A N D R O I D M O B I L E P R O G R A M M I N G** 

**Session 1: The Android platform, Java for Android and application fundamentals** 

Bang Nguyen · Senior Solution Architect · FPT Software 

<!-- End of page 1 -->

---


![](session-01-assets/session-01.pdf-0002-00.png)



![](session-01-assets/session-01.pdf-0002-01.png)


**C O U R S E I N T R O D U C T I O N** 

## **Course introduction** 

Course map · Assessment · Policies 

2 

<!-- End of page 2 -->

---

**C O U R S E I N T R O D U C T I O N** 

### **Course map: 8 sessions** 


![](session-01-assets/session-01.pdf-0003-02.png)


##### 8 weekly sessions 

|**Level**|**Sessions**|**Topics**|
|---|---|---|
|1 Platform foundations|S1|Platform, Java, app fundamentals|
|2 User interface|S2, S3|Views; components, navigation, lists|
|3 Data|S4, S5|Architecture and Room; networking|
|4 Production|S6, S7|Device and security; testing, release|
|Capstone|S8|Group presentations, final scores|



3 

Android Mobile Programming  ·  Session 1 

<!-- End of page 3 -->

---

**C O U R S E I N T R O D U C T I O N** 

### **Assessment** 


![](session-01-assets/session-01.pdf-0004-02.png)


|**Checkpoint**|**Weight**|**Mode**|**Timing**|
|---|---|---|---|
|Personal projects:<br>Calculator, Food Review|50%|Individual,<br>at home|Calculator due before Session 4; Food Review released in<br>Session 3; dates on the LMS|
|Final – Group|50%|Team of 3<br>to 5|Teams form in Session 5, due date on the LMS|



4 

Android Mobile Programming  ·  Session 1 

<!-- End of page 4 -->

---

**C O U R S E I N T R O D U C T I O N** 

### **Course policies** 

Attendance: at least 80%; tell us about absences in advance 

AI tools: allowed for learning Undisclosed or unexplained AI work is an integrity violation 


![](session-01-assets/session-01.pdf-0005-04.png)


No late individual exercise or final project without an approved reason 

Graded work: you must explain every part you submit 

Plagiarism or shared solutions: zero for that assessment 

5 

Android Mobile Programming  ·  Session 1 

<!-- End of page 5 -->

---

**P A R T 1** 


![](session-01-assets/session-01.pdf-0006-01.png)



![](session-01-assets/session-01.pdf-0006-02.png)


**The Android platform** Mobile approaches · Device limits · Platform layers · ART API levels · Tooling · Gradle · Project structure · Manifest 

**01** 

6 

<!-- End of page 6 -->

---

**L E C T U R E 1** 

### **Native, cross-platform and web apps** 


![](session-01-assets/session-01.pdf-0007-02.png)


|**Approach**|**Examples**|**Strengths**|**Trade-offs**|
|---|---|---|---|
|Native|Java or Kotlin on Android, Swift on iOS|Full API access, best<br>performance|One codebase per<br>platform|
|Cross-<br>platform|Flutter, React Native, KMP|Shared code, near-native UI|New APIs arrive later|
|Web and<br>PWA|Browser, installable PWA|No install, instant updates|Limited device access|
|This cour|se: native Android, Java, Views and XML layouts|||



7 

Android Mobile Programming  ·  Session 1 

<!-- End of page 7 -->

---

**L E C T U R E 1** 

### **What makes mobile different** 

Battery: every wake-up, network call and GPS fix costs charge 

Connectivity: offline, slow, metered or switching networks 

Interruptions: calls and app switches can happen at any moment 


![](session-01-assets/session-01.pdf-0008-05.png)


Memory: the system kills background apps to reclaim RAM 

Screens: small phones to tablets and foldables, two orientations 

Limited CPU and storage; phones throttle when they get hot 

8 

Android Mobile Programming  ·  Session 1 

<!-- End of page 8 -->

---

**L E C T U R E 1** 

### **Android platform architecture** 

A software stack on top of a Linux kernel 

Your app talks to the Java API framework 

ART runs app code; native libraries do heavy lifting 

The HAL hides each manufacturer's hardware 


![](session-01-assets/session-01.pdf-0009-06.png)



![](session-01-assets/session-01.pdf-0009-07.png)


9 

Android Mobile Programming  ·  Session 1 

<!-- End of page 9 -->

---

**L E C T U R E 1** 

### **From Java source to the Android Runtime** 


![](session-01-assets/session-01.pdf-0010-02.png)


javac compiles to JVM bytecode, D8 converts it to DEX 

Resources and manifest are compiled by AAPT2 

ART runs DEX: interpreter, JIT, then AOT from profiles 

No JVM on the phone; Java and Kotlin share one runtime 


![](session-01-assets/session-01.pdf-0010-07.png)


10 

Android Mobile Programming  ·  Session 1 

<!-- End of page 10 -->

---

**L E C T U R E 1** 

### **API levels and fragmentation** 


![](session-01-assets/session-01.pdf-0011-02.png)


|**Android**|**API**|**Why it matters to us**|
|---|---|---|
|8.0 Oreo|26|OurminSdk;java.time, notification channels|
|10|29|Scoped storage begins|
|13|33|Notification permission at runtime|
|15|35|Edge to edge enforced when targeting 35|
|16|36|OurcompileSdkandtargetSdk; always edge to edge|



minSdk oldest supported · targetSdk behaviour opted into · compileSdk APIs visible 

11 

Android Mobile Programming  ·  Session 1 

<!-- End of page 11 -->

---

**L E C T U R E 1** 

### **Tooling: Android Studio, SDK, emulator, device** 


![](session-01-assets/session-01.pdf-0012-02.png)


**Android Studio and the SDK** 

**Where the app runs** 

IDE built on IntelliJ IDEA, with a layout editor 

SDK Manager: platforms, build tools, platform-tools adb installs apps, reads logs, opens a shell 

Emulator: a virtual device (AVD) from a system image Phone: Developer options, then USB or wireless debugging 

The emulator reaches your laptop at 10.0.2.2 

12 

Android Mobile Programming  ·  Session 1 

<!-- End of page 12 -->

---

**L E C T U R E 1** 

### **Gradle: the build and its dependencies** 


![](session-01-assets/session-01.pdf-0013-02.png)


Gradle builds every Android app; scripts use the Kotlin DSL Versions live in gradle/libs.versions.toml Sync the project after editing any Gradle file 

_// app/build.gradle.kts_ plugins { alias(libs.plugins.android.application) } android { namespace = "vn.edu.course.helloworld" compileSdk = 36 defaultConfig { applicationId = "vn.edu.course.helloworld" minSdk = 26 targetSdk = 36 versionCode = 1 versionName = "1.0" } buildFeatures { viewBinding = true } } dependencies { implementation(libs.material) } 

kotlin 

13 

Android Mobile Programming  ·  Session 1 

<!-- End of page 13 -->

---

**L E C T U R E 1** 

### **Structure of an Android project** 


![](session-01-assets/session-01.pdf-0014-02.png)


|Oneappmodule; source setsmain,test,and|roidTest|
|---|---|
|**Path**|**What it holds**|
|settings.gradle.kts|Module list and repositories|
|gradle/libs.versions.toml|Plugin and library versions|
|app/build.gradle.kts|SDK levels, features, dependencies|
|app/src/main/java/|Java code invn.edu.course.helloworld|
|app/src/main/res/|Layouts, strings, drawables, themes|
|app/src/main/AndroidManifest.xml|Components and permissions|



14 

Android Mobile Programming  ·  Session 1 

<!-- End of page 14 -->

---

**L E C T U R E 1** 

### **The manifest** 

Declares components, permissions and intent filters 

Package and SDK levels now come from Gradle MAIN + LAUNCHER puts the activity on the home screen 


![](session-01-assets/session-01.pdf-0015-04.png)


xml 

<manifest xmlns:android="http://schemas.android.com/apk/res/android"> 

_<!-- Not in Hello World; the Chat app client needs it -->_ <uses-permission android:name="android.permission.INTERNET" /> <application android:label="@string/app_name" android:theme="@style/Theme.HelloWorld"> <activity android:name=".MainActivity" android:exported="true"> <intent-filter> <action android:name="android.intent.action.MAIN" /> <category android:name="android.intent.category.LAUNCHER" /> </intent-filter> </activity> </application> </manifest> 

15 

Android Mobile Programming  ·  Session 1 

<!-- End of page 15 -->

---


![](session-01-assets/session-01.pdf-0016-00.png)



![](session-01-assets/session-01.pdf-0016-01.png)


**A N D R O I D M O B I L E P R O G R A M M I N G** 

**Break: 10 minutes** 

<!-- End of page 16 -->

---

**P A R T 2** 


![](session-01-assets/session-01.pdf-0017-01.png)



![](session-01-assets/session-01.pdf-0017-02.png)


# **Java for Android** Classes · Interfaces · Immutable values · Null annotations · Static and inner Lambdas · Method references · Collections · switch and enums · java.time **02** 

17 

<!-- End of page 17 -->

---

**L E C T U R E 2** 

### **Classes and interfaces** 

A class bundles state and behaviour; new creates an object An interface is a contract; a class implements it 

Code against the interface, swap the implementation 


![](session-01-assets/session-01.pdf-0018-04.png)


java 

_// A contract: a rule that accepts or rejects an entry_ public interface EntryFilter { boolean matches(HistoryEntry entry); 

} 

_// One implementation: results without a decimal point_ public class WholeResultFilter implements EntryFilter { @Override 

public boolean matches(HistoryEntry entry) { return !entry.getResult().contains("."); } 

} 

EntryFilter filter = new WholeResultFilter(); filter.matches(new HistoryEntry("12+7", "19")); _// true_ filter.matches(new HistoryEntry("1÷4", "0.25")); _// false_ 

18 

Android Mobile Programming  ·  Session 1 

<!-- End of page 18 -->

---

**L E C T U R E 2** 

### **final fields and immutable value classes** 


![](session-01-assets/session-01.pdf-0019-02.png)


private final fields, assigned once in the constructor Getters and no setters: the object never changes 

To change it, make a new object; withX methods copy 

In Kotlin: data class HistoryEntry(val expression: String, val result: String) 

java 

public final class HistoryEntry { _// trimmed_ private final String expression; private final String result; 

public HistoryEntry(String expression, String result) { this.expression = expression; this.result = result; } public String getExpression() { return expression; } public String getResult() { return result; } _// equals, hashCode and toString: next slide_ } 

HistoryEntry sum = new HistoryEntry("12+7", "19"); CalculatorUiState state = new CalculatorUiState() .withHistory(Collections.singletonList(sum)); CalculatorUiState next = state.withExpression("19×2"); 

19 

Android Mobile Programming  ·  Session 1 

<!-- End of page 19 -->

---

**L E C T U R E 2** 

### **equals, hashCode and toString** 


![](session-01-assets/session-01.pdf-0020-02.png)


**Method Example Result** toString HistoryEntry(expression=12+7, System.out.println(sum) () result=19) sum.equals(new HistoryEntry("12+7", equals() true: same values "19")) == sum == new HistoryEntry("12+7", "19") false: two objects hashCode Objects.hash(expression, result) Equal objects, equal hash codes () Override equals and hashCode together; compare strings with equals 

20 

Android Mobile Programming  ·  Session 1 

<!-- End of page 20 -->

---

**L E C T U R E 2** 

### **Null references: @Nullable and @NonNull** 


![](session-01-assets/session-01.pdf-0021-02.png)


Any object reference in Java can be null 

import androidx.annotation.NonNull; import androidx.annotation.Nullable; 

java 

@Nullable and @NonNull document it; Android Studio and Lint warn 

@Nullable 

static HistoryEntry newest(@NonNull List<HistoryEntry> history) { return history.isEmpty() ? null : history.get(0); } 

Check for null before use, or fall back to a default 

HistoryEntry last = newest(new ArrayList<>()); _// null_ 

_// last.getResult();          // NullPointerException_ String shown = last != null ? last.getResult() : "0"; _// "0"_ int len = last == null ? 0 : last.getResult().length(); _// 0_ 

_// In CalculatorUiState: null means "no error"_ 

_// @Nullable private final CalcError error;_ 

21 

Android Mobile Programming  ·  Session 1 

<!-- End of page 21 -->

---

**L E C T U R E 2** 

### **static members, nested and inner classes** 


![](session-01-assets/session-01.pdf-0022-02.png)


static belongs to the class; static final makes a constant A static nested class has no link to an outer object Inner and anonymous classes keep the outer this 

An object that outlives its activity must not hold it 

public final class ResultFormatter { _// trimmed_ private static final int SIGNIFICANT_DIGITS = 12; private ResultFormatter() { } _// no instances_ public static String format(double value) { return new BigDecimal(value) .round(new MathContext(SIGNIFICANT_DIGITS)) .stripTrailingZeros() .toPlainString(); } } ResultFormatter.format(0.1 + 0.2); _// "0.3"_ public class MainActivity extends AppCompatActivity { private static final String TAG = "MainActivity"; static class Counter { int taps; } _// no link to the activity_ class Greeter { /* sees MainActivity.this */ } } 

java 

22 

Android Mobile Programming  ·  Session 1 

<!-- End of page 22 -->

---

**L E C T U R E 2** 

### **Anonymous classes, lambdas and method references** 


![](session-01-assets/session-01.pdf-0023-02.png)


A listener is an interface with one method 

A lambda implements that interface in one line 

_// Anonymous class: the long form_ 

binding.sayHelloButton.setOnClickListener(new View.OnClickListener() { @Override 

public void onClick(View v) { sayHello(); 

} 

java 

}); 

A method reference names an existing method: this::render 

_// Lambda: the same listener_ 

binding.sayHelloButton.setOnClickListener(v -> sayHello()); 

_// Our interface from slide 18 works the same way_ EntryFilter isWhole = e -> !e.getResult().contains("."); EntryFilter isLong = e -> e.getResult().length() > 4; 

_// Method references_ viewModel.getState().observe(this, this::render); _// Session 4_ history.forEach(System.out::println); 

23 

Android Mobile Programming  ·  Session 1 

<!-- End of page 23 -->

---

**L E C T U R E 2** 

### **Generics and collections: List and Map** 


![](session-01-assets/session-01.pdf-0024-02.png)


List<HistoryEntry>: the compiler checks the element type 

ArrayList to build a list, Map to look up by key 

List<HistoryEntry> history = Arrays.asList( 

new HistoryEntry("12+7", "19"), new HistoryEntry("6×7", "42"), new HistoryEntry("1÷4", "0.25"), new HistoryEntry("30×2", "60")); 

List<HistoryEntry> products = new ArrayList<>(); double total = 0; 

java 

for (HistoryEntry e : history) { 

if (e.getExpression().indexOf(Symbols.TIMES) >= 0) products.add(e); total += Double.parseDouble(e.getResult()); 

} 

Map<Character, List<HistoryEntry>> byOperator = new LinkedHashMap<>(); for (HistoryEntry e : history) { 

char op = operatorOf(e); _// first non-digit character_ byOperator.computeIfAbsent(op, k -> new ArrayList<>()).add(e); 

} 

24 

Android Mobile Programming  ·  Session 1 

<!-- End of page 24 -->

---

**L E C T U R E 2** 

### **switch and enums** 

An enum is a fixed set of named constants 

switch works on enums, char, int and String The arrow form has no fall-through and returns a value 


![](session-01-assets/session-01.pdf-0025-04.png)


java 

public enum CalcError { _// logic/CalcError.java, trimmed_ DIVISION_BY_ZERO, MISSING_OPERAND, OVERFLOW } 

static double calculate(char op, double a, double b) { return switch (op) { _// switch expression, Java 14+_ case Symbols.PLUS -> a + b; case Symbols.MINUS -> a - b; case Symbols.TIMES -> a * b; case Symbols.DIVIDE -> a / b; default -> throw new IllegalArgumentException("op: " + op); }; 

} 

_// ErrorMessages.messageRes: a classic switch statement_ switch (error) { 

case DIVISION_BY_ZERO: return R.string.error_division_by_zero; _// ... one case for each of the 11 values_ default: throw new IllegalArgumentException("Unknown: " + error); } 

25 

Android Mobile Programming  ·  Session 1 

<!-- End of page 25 -->

---

**L E C T U R E 2** 

### **Dates and times with java.time** 


![](session-01-assets/session-01.pdf-0026-02.png)


Instant: one moment in time, independent of time zones Format for display with a ZoneId and a DateTimeFormatter 

java 

import java.time.Duration; import java.time.Instant; import java.time.ZoneId; import java.time.format.DateTimeFormatter; 

Instant createdAt = Instant.now(); _// when "=" was pressed_ long millis = createdAt.toEpochMilli(); _// what Room stores (S4)_ Instant back = Instant.ofEpochMilli(millis); 

Part of Android from API 26, our minSdk 

DateTimeFormatter fmt = DateTimeFormatter .ofPattern("dd/MM/yyyy HH:mm") .withZone(ZoneId.systemDefault()); String shown = fmt.format(createdAt); _// "05/11/2026 14:32"_ boolean recent = Duration.between(createdAt, Instant.now()) .toMinutes() < 5; 

26 

Android Mobile Programming  ·  Session 1 

<!-- End of page 26 -->

---

**L E C T U R E 2** 

### **Optional: the same in Kotlin** 

For students who plan to take the Kotlin option 

val is read-only, var can change; the type follows the name String? may be null; ?. and ?: handle it 

data class writes equals, hashCode, toString and copy 


![](session-01-assets/session-01.pdf-0027-05.png)


kotlin 

data class HistoryEntry(val expression: String, val result: String) 

val sum = HistoryEntry("12+7", "19") _// no new_ val next = sum.copy(result = "20") _// like a withX method_ var count = 0 _// var can be reassigned_ 

val last: HistoryEntry? = history.firstOrNull() val shown = last?.result ?: "0" _// "0" when last is null // last.result                          // compile error_ 

binding.sayHelloButton.setOnClickListener { sayHello() } val products = history.filter { Symbols.TIMES in it.expression } 

fun calculate(op: Char, a: Double, b: Double) = when (op) { Symbols.PLUS -> a + b Symbols.TIMES -> a * b else -> error("Not an operator: $op") } 

27 

Android Mobile Programming  ·  Session 1 

<!-- End of page 27 -->

---

**P A R T 3** 


![](session-01-assets/session-01.pdf-0028-01.png)



![](session-01-assets/session-01.pdf-0028-02.png)


**Components and the lifecycle** Four components · Starting an app · Activity and process lifecycles Saving state · Debugging · Live demo · Homework · Quiz 

**03** 

28 

<!-- End of page 28 -->

---

**L E C T U R E 3** 

### **The four application components** 


![](session-01-assets/session-01.pdf-0029-02.png)


|**Component**|**Job**|**Example in the course apps**|
|---|---|---|
|Activity|One screen with a UI|Hello World'sMainActivity|
|Service|Work without a UI|Chat app outbox (S5 uses WorkManager)|
|BroadcastReceiver|Reacts to system events|Language changed, device booted|
|ContentProvider|Shares data with other apps|Media store behind the Chat app photo picker|



Declared in the manifest; created by the system, never with new 

29 

Android Mobile Programming  ·  Session 1 

<!-- End of page 29 -->

---

**L E C T U R E 3** 

### **How the system starts an app** 


![](session-01-assets/session-01.pdf-0030-02.png)


Components start from intents, not from your main 

No process yet: Zygote forks a new one 

Then Application, then the activity callbacks 


![](session-01-assets/session-01.pdf-0030-06.png)


30 

Android Mobile Programming  ·  Session 1 

<!-- End of page 30 -->

---

**L E C T U R E 3** 

### **The activity lifecycle** 

The system calls these methods; you override them Visible after onStart, interactive after onResume 

Rotation destroys and recreates the activity 

A killed process skips onDestroy 


![](session-01-assets/session-01.pdf-0031-05.png)



![](session-01-assets/session-01.pdf-0031-06.png)


31 

Android Mobile Programming  ·  Session 1 

<!-- End of page 31 -->

---

**L E C T U R E 3** 

### **Watching the lifecycle in Logcat** 


![](session-01-assets/session-01.pdf-0032-02.png)


Always call super first in each callback binding is a field, assigned in onCreate View Binding: ActivityMainBinding from activity_main.xml 

public class MainActivity extends AppCompatActivity { private static final String TAG = "MainActivity"; private ActivityMainBinding binding; @Override protected void onCreate(@Nullable Bundle savedInstanceState) { super.onCreate(savedInstanceState); binding = ActivityMainBinding.inflate(getLayoutInflater()); setContentView(binding.getRoot()); Log.d(TAG, "onCreate, restored=" + (savedInstanceState != null)); } @Override protected void onStart() { super.onStart(); Log.d(TAG, "onStart"); } _// onResume, onPause, onStop, onDestroy: the same pattern_ } 

java 

32 

Android Mobile Programming  ·  Session 1 

<!-- End of page 32 -->

---

**L E C T U R E 3** 

### **The process lifecycle** 


![](session-01-assets/session-01.pdf-0033-02.png)


|**Process state**|**Example**|**Chance of being killed**|
|---|---|---|
|Foreground|Hello World on screen|Lowest, last resort|
|Visible|Partly hidden behind a dialog|Very low|
|Service|Running a started service|Low|
|Cached|In the background, in recents|High: killed first|



Killed while cached? Saved instance state rebuilds the screen 

33 

Android Mobile Programming  ·  Session 1 

<!-- End of page 33 -->

---

**L E C T U R E 3** 

### **Saving and restoring instance state** 


![](session-01-assets/session-01.pdf-0034-02.png)


Inside MainActivity; KEY_NAME is a constant next to TAG 

Put small UI state in the Bundle; read it back in onCreate 

Views with an id, like EditText, save their own text 

@Nullable private String greetedName; @Override protected void onCreate(@Nullable Bundle savedInstanceState) { super.onCreate(savedInstanceState); binding = ActivityMainBinding.inflate(getLayoutInflater()); setContentView(binding.getRoot()); if (savedInstanceState != null) { greetedName = savedInstanceState.getString(KEY_NAME); } showGreeting(); binding.sayHelloButton.setOnClickListener(v -> sayHello()); } 

java 

@Override protected void onSaveInstanceState(@NonNull Bundle outState) { super.onSaveInstanceState(outState); outState.putString(KEY_NAME, greetedName); } 

34 

Android Mobile Programming  ·  Session 1 

<!-- End of page 34 -->

---

**L E C T U R E 3** 

### **Debugging and coding conventions** 


![](session-01-assets/session-01.pdf-0035-02.png)


**Logcat** 

Log.d(TAG, "..."); levels v, d, i, w, e Filter: package:mine tag:MainActivity Crash: find the first stack line in your package 

**The debugger** 

Click the gutter to set a breakpoint Debug 'app', or attach to a running process Step over, step into, evaluate expression 

**Conventions: Java naming, a TAG per class, snake_case resources** 

35 

Android Mobile Programming  ·  Session 1 

<!-- End of page 35 -->

---

**L E C T U R E 3** 

### **Live demo: creating the Hello World app** 

|New project: Empty Views Activity,<br>vn.edu.course.helloworld, API 26|
|---|
|Tour: manifest, layout,MainActivity,<br>Gradle files|
|Enable View Binding; add lifecycle logs,<br>name field and greeting|
|Run on the emulator; rotate, press Home,<br>return|
|Kill the process in the background; reopen<br>from recents|
|Set a breakpoint inonCreateand debug|




![](session-01-assets/session-01.pdf-0036-03.png)



![](session-01-assets/session-01.pdf-0036-04.png)


36 

Android Mobile Programming  ·  Session 1 

<!-- End of page 36 -->

---

**L E C T U R E 3** 

### **Toolchain: ready before Session 2** 

#### **Install** 

Android Studio, the course release SDK Platform 36 and an API 36 emulator image 


![](session-01-assets/session-01.pdf-0037-04.png)


#### **Check** 

SDK Manager lists Android 16 (API 36) Device Manager: the emulator boots to its home screen 

adb devices and git --version both answer 

**16 GB RAM recommended** 

37 

Android Mobile Programming  ·  Session 1 

<!-- End of page 37 -->

---

**L E C T U R E 3** 

### **Quiz: check your understanding** 

Q1. What does ART execute on the device? Q3. Two HistoryEntry objects with equal values: a == b? a.equals(b)? 

- Q5. After process death, what does the user get back? 


![](session-01-assets/session-01.pdf-0038-04.png)


Q2. What do minSdk, targetSdk and compileSdk each control? 

Q4. What happens to an activity's fields when the phone rotates? 

Answer on paper first; ungraded, for selfassessment 

38 

Android Mobile Programming  ·  Session 1 

<!-- End of page 38 -->

---

**L E C T U R E 3** 

### **Homework: Hello World, before Session 2** 


![](session-01-assets/session-01.pdf-0039-02.png)


Review unfamiliar Java topics in "Learn Java" on dev.java 

Install Android Studio, SDK 36 and an emulator image 

One screen: name field, "Say hello" button, greeting 

Empty field: show a Toast; all text in strings.xml 

Log from onCreate; push to a personal Git repository 

Upload the repo link and a screenshot to the LMS 

39 

Android Mobile Programming  ·  Session 1 

<!-- End of page 39 -->

---

**L E C T U R E 3** 

### **Hello World code: strings.xml** 


![](session-01-assets/session-01.pdf-0040-02.png)


res/values/strings.xml: every visible text 

Put your own name and student ID in 

%1$s, %2$s: filled in by getString 

<resources> 

<string name="app_name">Say Hello</string> <string name="student_name" translatable="false">Đại Bàng</string> <string name="student_id" translatable="false">UID0001</string> _<!-- %1$s: student name, %2$s: student ID -->_ <string name="greeting_intro">I am %1$s, student ID %2$s.</string> <string name="greeting_pattern">Hello, %1$s!</string> <string name="name_hint">Your name</string> <string name="say_hello">Say hello</string> <string name="toast_enter_name">Please enter a name</string> </resources> 

xml 

40 

Android Mobile Programming  ·  Session 1 

<!-- End of page 40 -->

---

**L E C T U R E 3** 

### **Hello World code: the layout (1 of 2)** 


![](session-01-assets/session-01.pdf-0041-02.png)


res/layout/activity_main. xml; replace the template's file The root keeps the id main, used for the window insets 0dp width: stretch between the start and end constraints 

<androidx.constraintlayout.widget.ConstraintLayout xmlns:android="http://schemas.android.com/apk/res/android" xmlns:app="http://schemas.android.com/apk/res-auto" android:id="@+id/main" android:layout_width="match_parent" android:layout_height="match_parent"> <TextView android:id="@+id/greetingText" android:layout_width="0dp" android:layout_height="wrap_content" android:layout_marginHorizontal="24dp" android:gravity="center" android:textAppearance="?attr/textAppearanceHeadlineSmall" app:layout_constraintVertical_chainStyle="packed" app:layout_constraintTop_toTopOf="parent" app:layout_constraintBottom_toTopOf="@id/nameInput" app:layout_constraintStart_toStartOf="parent" app:layout_constraintEnd_toEndOf="parent" /> 

xml 

41 

Android Mobile Programming  ·  Session 1 

<!-- End of page 41 -->

---

**L E C T U R E 3** 

### **Hello World code: the layout (2 of 2)** 

Continues the same file after the TextView 

###### <EditText 

android:id="@+id/nameInput" android:layout_width="0dp" android:layout_height="wrap_content" android:layout_marginHorizontal="24dp" android:layout_marginTop="32dp" android:autofillHints="name" android:hint="@string/name_hint" android:inputType="textPersonName|textCapWords" app:layout_constraintTop_toBottomOf="@id/greetingText" app:layout_constraintBottom_toTopOf="@id/sayHelloButton" app:layout_constraintStart_toStartOf="parent" app:layout_constraintEnd_toEndOf="parent" /> 

Texts come from @string/..., never typed in 


![](session-01-assets/session-01.pdf-0042-06.png)


###### xml 

###### <Button 

android:id="@+id/sayHelloButton" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginTop="16dp" android:text="@string/say_hello" app:layout_constraintTop_toBottomOf="@id/nameInput" app:layout_constraintBottom_toBottomOf="parent" app:layout_constraintStart_toStartOf="parent" app:layout_constraintEnd_toEndOf="parent" /> 

</androidx.constraintlayout.widget.ConstraintLayout> 

42 

Android Mobile Programming  ·  Session 1 

<!-- End of page 42 -->

---

**L E C T U R E 3** 

### **Hello World code: MainActivity.onCreate** 


![](session-01-assets/session-01.pdf-0043-02.png)


The whole onCreate: slides 32 and 34 plus the template's insets code 

Fields: TAG, KEY_NAME, binding, greetedName Alt+Enter adds the imports 

@Override protected void onCreate(@Nullable Bundle savedInstanceState) { super.onCreate(savedInstanceState); EdgeToEdge.enable(this); binding = ActivityMainBinding.inflate(getLayoutInflater()); setContentView(binding.getRoot()); ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> { Insets bars = insets.getInsets( WindowInsetsCompat.Type.systemBars()); v.setPadding(bars.left, bars.top, bars.right, bars.bottom); return insets; }); if (savedInstanceState != null) { greetedName = savedInstanceState.getString(KEY_NAME); } Log.d(TAG, "onCreate, restored=" + (savedInstanceState != null)); showGreeting(); binding.sayHelloButton.setOnClickListener(v -> sayHello()); } 

java 

43 

Android Mobile Programming  ·  Session 1 

<!-- End of page 43 -->

---

**L E C T U R E 3** 

### **Hello World code: saying hello** 


![](session-01-assets/session-01.pdf-0044-02.png)


sayHello(): read the field, Toast if empty 

showGreeting(): one place that sets the greeting text 

getString fills the placeholders from slide 40 

private void sayHello() { String name = binding.nameInput.getText().toString().trim(); if (name.isEmpty()) { 

Toast.makeText(this, R.string.toast_enter_name, Toast.LENGTH_SHORT).show(); } else { greetedName = name; showGreeting(); } } 

private void showGreeting() { if (greetedName == null) { binding.greetingText.setText(getString( R.string.greeting_intro, getString(R.string.student_name), getString(R.string.student_id))); } else { binding.greetingText.setText( getString(R.string.greeting_pattern, greetedName)); } } 

java 

44 

Android Mobile Programming  ·  Session 1 

<!-- End of page 44 -->

---

**L E C T U R E 3** 

### **Summary and before Session 2** 

Android: Linux kernel to apps; Java becomes DEX run by ART 

Java: immutable classes, null checks, lambdas, collections 

Read: Platform architecture, App fundamentals, Activity lifecycle 


![](session-01-assets/session-01.pdf-0045-05.png)


Gradle sets SDK levels; the manifest declares components 

The system drives the lifecycle; save small state in a Bundle 

Do: Java review, toolchain, Hello World before Session 2 

45 

Android Mobile Programming  ·  Session 1 

<!-- End of page 45 -->

---

