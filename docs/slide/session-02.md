
![](session-02-assets/session-02.pdf-0001-00.png)



![](session-02-assets/session-02.pdf-0001-01.png)


**A N D R O I D M O B I L E P R O G R A M M I N G** 

# **Session 2: User interface design with Views** 

Bang Nguyen · Senior Solution Architect · FPT Software 

<!-- End of page 1 -->

---

**R E V I E W** 


![](session-02-assets/session-02.pdf-0002-01.png)



![](session-02-assets/session-02.pdf-0002-02.png)


# **Review** 

Session 1 recap · Hello World homework 

2 

<!-- End of page 2 -->

---

**R E V I E W** 

## **Session 1 in six points** 

Android stack: Linux kernel, HAL, ART, libraries, framework 

Activity lifecycle: onCreate to onDestroy Instance state: onSaveInstanceState and the Bundle 


![](session-02-assets/session-02.pdf-0003-04.png)


Four components: Activity, Service, BroadcastReceiver, ContentProvider 

Rotation destroys and recreates the Activity 

Java: immutable classes, null checks, lambdas 

3 

Android Mobile Programming  ·  Session 2 

<!-- End of page 3 -->

---

**R E V I E W** 

## **Hello World: what we learned from it** 

**What the homework checked** 

Empty Views Activity, Java, minimum API 26 Layout in XML, click listener in MainActivity 

All text in strings.xml, Logcat line in onCreate 


![](session-02-assets/session-02.pdf-0004-05.png)


### **Typical problems** 

Emulator does not start: virtualization off 

Text typed straight into the layout XML No Toast when the name is empty Project not pushed, or no README 

**Today: the three findViewById calls become View Binding** 

4 

Android Mobile Programming  ·  Session 2 

<!-- End of page 4 -->

---

**P A R T 1** 


![](session-02-assets/session-02.pdf-0005-01.png)



![](session-02-assets/session-02.pdf-0005-02.png)


**Building screens with Views** View hierarchy · Measure, layout, draw · XML and View Binding Layouts · Widgets · Listeners 

**01** 

5 

<!-- End of page 5 -->

---

**L E C T U R E 1** 

## **The View hierarchy** 


![](session-02-assets/session-02.pdf-0006-02.png)


A screen is a tree of View objects 

ViewGroup: a View that holds and positions children Widgets are leaves: TextView, Button, ImageView setContentView attaches the tree to the window 

One tree per window; drawn parent before children 


![](session-02-assets/session-02.pdf-0006-06.png)


6 

Android Mobile Programming  ·  Session 2 

<!-- End of page 6 -->

---

**L E C T U R E 1** 

## **Measure, layout and draw** 


![](session-02-assets/session-02.pdf-0007-02.png)


Measure: each View reports its size, top down Layout: each parent places its children 

Draw: each View paints itself onto the canvas requestLayout() runs all three passes again invalidate() only redraws 


![](session-02-assets/session-02.pdf-0007-05.png)


7 

Android Mobile Programming  ·  Session 2 

<!-- End of page 7 -->

---

**L E C T U R E 1** 

## **XML layouts or views built in code** 

### **Declared in XML** 

Live preview and design view in Android Studio Qualifiers pick variants: layout-land, layout-sw600dp Structure stays separate from behaviour 


![](session-02-assets/session-02.pdf-0008-04.png)


### **Built in Java code** 

TextView(context), then addView(...) 

Useful when the number of views is known only at runtime 

Harder to read, no preview, no automatic variants 

**Course rule: layouts in XML, behaviour in Java** 

8 

Android Mobile Programming  ·  Session 2 

<!-- End of page 8 -->

---

**L E C T U R E 1** 

## **View Binding replaces findViewById** 


![](session-02-assets/session-02.pdf-0009-02.png)


One generated class per layout: activity_main.xml gives ActivityMainBinding One field per view with an ID, already typed IDs missing from some variants become @Nullable 

java 

_// app/build.gradle.kts, inside android { }_ buildFeatures { viewBinding = true } _// MainActivity.java_ public class MainActivity extends AppCompatActivity { private ActivityMainBinding binding; @Override protected void onCreate(Bundle savedInstanceState) { EdgeToEdge.enable(this); super.onCreate(savedInstanceState); binding = ActivityMainBinding.inflate(getLayoutInflater()); setContentView(binding.getRoot()); _// the template's window insets code stays here_ bindKeys(); } } 

9 

Android Mobile Programming  ·  Session 2 

<!-- End of page 9 -->

---

**L E C T U R E 1** 

## **Choosing a layout** 


![](session-02-assets/session-02.pdf-0010-02.png)


|**Layout**|**Places children**|**Use it for**|
|---|---|---|
|ConstraintLayout|By constraints to parent and siblings|Most full screens|
|LinearLayout|In one row or one column|A short stack of a few views|
|FrameLayout|On top of each other|One child, overlays, containers|



Default: ConstraintLayout at the root, kept flat 

10 

Android Mobile Programming  ·  Session 2 

<!-- End of page 10 -->

---

**L E C T U R E 1** 

## **ConstraintLayout in XML** 

Each child needs a horizontal and a vertical constraint 0dp means "match constraints": stretch between them Avoid match_parent on children of ConstraintLayout A Guideline splits display and keypad at 35% 


![](session-02-assets/session-02.pdf-0011-03.png)


xml 

<TextView android:id="@+id/resultText" android:layout_width="0dp" android:layout_height="wrap_content" android:layout_marginHorizontal="@dimen/display_margin" android:gravity="end" android:textSize="@dimen/result_text_size" app:layout_constraintBottom_toTopOf="@id/displayGuideline" app:layout_constraintStart_toStartOf="parent" app:layout_constraintEnd_toEndOf="parent" /> 

<androidx.constraintlayout.widget.Guideline android:id="@+id/displayGuideline" android:layout_width="wrap_content" android:layout_height="wrap_content" android:orientation="horizontal" app:layout_constraintGuide_percent="0.35" /> 

11 

Android Mobile Programming  ·  Session 2 

<!-- End of page 11 -->

---

**L E C T U R E 1** 

## **Avoid deep hierarchies** 


![](session-02-assets/session-02.pdf-0012-02.png)


Every level adds measure and layout work 

Nested weights can measure leaves many times Same screen, fewer levels: ConstraintLayout 

Check depth with Layout Inspector 


![](session-02-assets/session-02.pdf-0012-06.png)


12 

Android Mobile Programming  ·  Session 2 

<!-- End of page 12 -->

---

**L E C T U R E 1** 

## **Common widgets** 


![](session-02-assets/session-02.pdf-0013-02.png)


|**Need**|**Widget**|**Key API**|
|---|---|---|
|Show text|TextView|text,textAppearance|
|Text input|TextInputLayout+TextInputEditText|addTextChangedListener,setError|
|Action|Button(becomesMaterialButton)|setOnClickListener|
|Yes or no|CheckBox,MaterialSwitch|setOnCheckedChangeListener|
|Image|ImageView|setImageResource,contentDescription|
|Busy state|CircularProgressIndicator|show(),hide()|



13 

Android Mobile Programming  ·  Session 2 

<!-- End of page 13 -->

---

**L E C T U R E 1** 

## **Handling events with listeners** 


![](session-02-assets/session-02.pdf-0014-02.png)


A listener is a lambda the View calls back Change the state, then call one render() A long click returns true when it handled the event 

In Kotlin: binding.buttonClear.setOn ClickListener { clear() } 


![](session-02-assets/session-02.pdf-0014-05.png)


<!-- Start of picture text -->
java<br><!-- End of picture text -->

private String expression = ""; private void bindKeys() { binding.buttonDivide.setOnClickListener(v -> { expression += Symbols.DIVIDE; render(); }); binding.buttonDelete.setOnClickListener(v -> { if (!expression.isEmpty()) { expression = expression.substring(0, expression.length() - 1); } render(); }); binding.buttonDelete.setOnLongClickListener(v -> { clear(); return true; }); binding.buttonClear.setOnClickListener(v -> clear()); } private void clear() { expression = ""; render(); } private void render() { binding.expressionText.setText(expression); } 

14 

Android Mobile Programming  ·  Session 2 

<!-- End of page 14 -->

---


![](session-02-assets/session-02.pdf-0015-00.png)



![](session-02-assets/session-02.pdf-0015-01.png)


**A N D R O I D M O B I L E P R O G R A M M I N G** 

**Break: 10 minutes** 

<!-- End of page 15 -->

---

**P A R T 2** 


![](session-02-assets/session-02.pdf-0016-01.png)



![](session-02-assets/session-02.pdf-0016-02.png)


**Resources, menus and accessibility** Resources and qualifiers · Languages · Themes and dark theme Screen sizes and rotation · Menus · Accessibility · Quiz 

**02** 

16 

<!-- End of page 16 -->

---

**L E C T U R E 2** 

## **App resources** 


![](session-02-assets/session-02.pdf-0017-02.png)


|**Resource**|**File**|**Referenced as**|
|---|---|---|
|Strings|values/strings.xml|@string/cd_delete|
|Dimensions|values/dimens.xml|@dimen/display_margin|
|Colours|values/colors.xml|@color/indigo_40|
|Themes, styles|values/themes.xml|@style/Theme.Calculator|
|Drawables|drawable/ic_backspace.xml|@drawable/ic_backspace|
|Layouts|layout/activity_main.xml|R.layout.activity_main|



#### From Java: getString(R.string.cd_delete) 

17 

Android Mobile Programming  ·  Session 2 

<!-- End of page 17 -->

---

**L E C T U R E 2** 

## **Configuration qualifiers** 

Qualifier in the folder name: values-vi, values-night, layout-land Android matches folders to the current configuration 

Most specific match wins, by a fixed precedence 

Missing in the variant: falls back to the default 

Always keep a complete default folder 


![](session-02-assets/session-02.pdf-0018-06.png)



![](session-02-assets/session-02.pdf-0018-07.png)


18 

Android Mobile Programming  ·  Session 2 

<!-- End of page 18 -->

---

**L E C T U R E 2** 

## **Two languages: English and Vietnamese** 


![](session-02-assets/session-02.pdf-0019-02.png)


values holds the default, here English 

values-vi holds only translated strings 

Same name, same placeholders, real diacritics 

xml 

_<!-- res/values/strings.xml -->_ 

<resources> 

<string name="app_name">Calculator</string> <string name="key_divide" translatable="false">÷</string> <string name="cd_delete">Delete last character</string> <string name="cd_divide">Divide</string> <string name="menu_history">History</string> </resources> 

_<!-- res/values-vi/strings.xml -->_ <resources> 

<string name="app_name">Máy tính</string> <string name="cd_delete">Xóa ký tự cuối</string> <string name="cd_divide">Chia</string> <string name="menu_history">Lịch sử</string> </resources> 

19 

Android Mobile Programming  ·  Session 2 

<!-- End of page 19 -->

---

**L E C T U R E 2** 

## **Themes, styles and dark theme** 


![](session-02-assets/session-02.pdf-0020-02.png)


Theme: app-wide attributes, set once in the manifest 

Style: a reusable set of attributes for one kind of view 

_<!-- res/values/themes.xml -->_ <style name="Theme.Calculator" parent="Theme.Material3.DayNight.NoActionBar"> <item name="colorPrimary">@color/indigo_40</item> </style> 

xml 

values-night overrides colours for dark theme 

_<!-- res/values-night/themes.xml -->_ <style name="Theme.Calculator" parent="Theme.Material3.DayNight.NoActionBar"> <item name="colorPrimary">@color/indigo_80</item> </style> 

_<!-- res/values/styles.xml -->_ <style name="Widget.Calculator.Button.Operator"> <item name="backgroundTint">?attr/colorPrimaryContainer</item> </style> 

20 

Android Mobile Programming  ·  Session 2 

<!-- End of page 20 -->

---

**L E C T U R E 2** 

## **Screen sizes and orientation** 

### **Units and stretching** 

dp for sizes, sp for text, never px 

- 0dp with constraints stretches to any width 

Vector drawables scale to every density 


![](session-02-assets/session-02.pdf-0021-06.png)


### **Layout variants** 

layout-land: landscape arrangement layout-sw600dp: tablets and unfolded foldables Same view IDs in every variant 

**Test on a resizable emulator, both orientations** 

21 

Android Mobile Programming  ·  Session 2 

<!-- End of page 21 -->

---

**L E C T U R E 2** 

## **What rotation does to your screen** 


![](session-02-assets/session-02.pdf-0022-02.png)


Rotation is a configuration change Activity destroyed and recreated, new layout inflated Views with an ID save their own state 

TextView text and your fields are lost Save them in onSaveInstanceState 


![](session-02-assets/session-02.pdf-0022-05.png)


22 

Android Mobile Programming  ·  Session 2 

<!-- End of page 22 -->

---

**L E C T U R E 2** 

## **App bar and options menu** 

Menu items live in res/menu, one XML file per menu app:showAsAction="ifRoom" puts an icon in the bar MaterialToolbar as the app bar: setSupportActionBar 


![](session-02-assets/session-02.pdf-0023-03.png)


java 

_// in onCreate: setSupportActionBar(binding.toolbar);_ 

@Override public boolean onCreateOptionsMenu(Menu menu) { getMenuInflater().inflate(R.menu.menu_main, menu); return true; 

} 

@Override public boolean onOptionsItemSelected(@NonNull MenuItem item) { int id = item.getItemId(); if (id == R.id.action_history) { showHistory(); return true; } else if (id == R.id.action_clear_history) { clearHistory(); return true; } return super.onOptionsItemSelected(item); } 

23 

Android Mobile Programming  ·  Session 2 

<!-- End of page 23 -->

---

**L E C T U R E 2** 

## **Context menu and popup menu** 

**Context menu** 

Opens on a long press of a registered view registerForContextMenu(view) onCreateContextMenu, onContextItemSelected 


![](session-02-assets/session-02.pdf-0024-04.png)


### **Popup menu** 

Anchored to a view, such as a "more" icon PopupMenu(context, anchor), inflate, then show() 

setOnMenuItemClickListener handles the choice 

**All three menus use the same res/menu XML** 

24 

Android Mobile Programming  ·  Session 2 

<!-- End of page 24 -->

---

**L E C T U R E 2** 

## **Accessibility basics** 

contentDescription on images and icononly buttons 

Touch targets at least 48dp by 48dp 

Text in sp so font scaling works 


![](session-02-assets/session-02.pdf-0025-05.png)


Decorative images: importantForAccessibility="no" 

Text contrast at least 4.5:1, large text 3:1 

Check with TalkBack and Accessibility Scanner 

25 

Android Mobile Programming  ·  Session 2 

<!-- End of page 25 -->

---

**L E C T U R E 2** 

## **Case study: one screen, many configurations** 


![](session-02-assets/session-02.pdf-0026-02.png)


Vietnamese locale: which labels changed, which did not? 

Dark theme: any text that disappears? 

Landscape: what happens to the display? 

Largest font size: do keys and title clip? 

TalkBack: is every key announced clearly? 

Accessibility Scanner: fix what it reports 

26 

Android Mobile Programming  ·  Session 2 

<!-- End of page 26 -->

---

**L E C T U R E 2** 

## **Quiz: five questions** 

1. Which pass decides how big each view is? 

3. Vietnamese device, string missing in values-vi: what shows? 


![](session-02-assets/session-02.pdf-0027-04.png)


   2. What does View Binding generate from activity_main.xml? 

   4. After rotation, which content is lost by default? 

5. Minimum touch target, and contrast for normal text? 

27 

Android Mobile Programming  ·  Session 2 

<!-- End of page 27 -->

---


![](session-02-assets/session-02.pdf-0028-00.png)



![](session-02-assets/session-02.pdf-0028-01.png)


**P A R T 3** 

# **Calculator demo and exercise** 

Demo: the calculator skeleton · Calculator code Exercise: Calculator UI, the start of the Calculator assignment 

**03** 

28 

<!-- End of page 28 -->

---

**E X E R C I S E** 

## **Demo 2: the calculator skeleton** 

|New project|
|---|
|vn.edu.course.calculator, Empty<br>Views Activity|
|Toolbar, expression and result lines,<br>guideline at 35%|
|One row of keys: C, delete, divide in a<br>chain|
|Turn on View Binding and wire<br>bindKeys()|
|Tap ÷ twice, then delete; long-press delete|
|Open Layout Inspector: count the levels|




![](session-02-assets/session-02.pdf-0029-03.png)



![](session-02-assets/session-02.pdf-0029-04.png)


29 

Android Mobile Programming  ·  Session 2 

<!-- End of page 29 -->

---

**E X E R C I S E** 

## **Calculator code: the display** 

Inside the template's root, in place of "Hello World" Then the guideline and resultText from slide 11 In onCreate: setSupportActionBar(bindi ng.toolbar) 


![](session-02-assets/session-02.pdf-0030-03.png)


xml 

<com.google.android.material.appbar.MaterialToolbar android:id="@+id/toolbar" android:layout_width="0dp" android:layout_height="?attr/actionBarSize" app:layout_constraintTop_toTopOf="parent" app:layout_constraintStart_toStartOf="parent" app:layout_constraintEnd_toEndOf="parent" /> 

<TextView 

android:id="@+id/expressionText" android:layout_width="0dp" android:layout_height="0dp" android:layout_marginHorizontal="@dimen/display_margin" android:gravity="end|bottom" android:hint="@string/expression_hint" android:textColor="?attr/colorOnSurface" app:layout_constraintTop_toBottomOf="@id/toolbar" app:layout_constraintBottom_toTopOf="@id/resultText" app:layout_constraintStart_toStartOf="parent" app:layout_constraintEnd_toEndOf="parent" /> 

30 

Android Mobile Programming  ·  Session 2 

<!-- End of page 30 -->

---

**E X E R C I S E** 

## **Calculator code: the top row of keys (1 of 2)** 

Three keys joined in a horizontal chain below the guideline Weights 2, 1, 1: C is twice as wide 

<Button 

android:id="@+id/buttonClear" style="@style/Widget.Calculator.Button.Function" android:layout_width="0dp" android:layout_height="wrap_content" android:text="@string/key_clear" android:contentDescription="@string/cd_clear" app:layout_constraintHorizontal_weight="2" app:layout_constraintTop_toTopOf="@id/displayGuideline" app:layout_constraintStart_toStartOf="parent" app:layout_constraintEnd_toStartOf="@id/buttonDelete" /> 

The delete key shows an icon, so it needs a description 

<com.google.android.material.button.MaterialButton android:id="@+id/buttonDelete" style="@style/Widget.Calculator.Button.Function" android:layout_width="0dp" android:layout_height="wrap_content" android:contentDescription="@string/cd_delete" app:icon="@drawable/ic_backspace" app:iconGravity="textStart" app:iconPadding="0dp" app:layout_constraintHorizontal_weight="1" app:layout_constraintTop_toTopOf="@id/displayGuideline" app:layout_constraintStart_toEndOf="@id/buttonClear" app:layout_constraintEnd_toStartOf="@id/buttonDivide" /> 


![](session-02-assets/session-02.pdf-0031-07.png)


xml 

31 

Android Mobile Programming  ·  Session 2 

<!-- End of page 31 -->

---

**E X E R C I S E** 

## **Calculator code: the top row of keys (2 of 2)** 


![](session-02-assets/session-02.pdf-0032-02.png)


The last key of the chain ends at the parent Text from @string/key_divide, the real ÷ character 

Operator style: a different colour from C and delete 

<Button 

android:id="@+id/buttonDivide" style="@style/Widget.Calculator.Button.Operator" android:layout_width="0dp" android:layout_height="wrap_content" android:text="@string/key_divide" android:contentDescription="@string/cd_divide" app:layout_constraintHorizontal_weight="1" app:layout_constraintTop_toTopOf="@id/displayGuideline" app:layout_constraintStart_toEndOf="@id/buttonDelete" app:layout_constraintEnd_toEndOf="parent" /> 

xml 

32 

Android Mobile Programming  ·  Session 2 

<!-- End of page 32 -->

---

**E X E R C I S E** 

## **Calculator code: the key styles** 


![](session-02-assets/session-02.pdf-0033-02.png)


res/values/styles.xml: the look shared by every key 

Child styles inherit by name: Button.Function Colours are theme attributes, so dark theme works 

xml 

<resources> <style name="Widget.Calculator.Button" parent="Widget.Material3.Button"> 

<item name="android:layout_margin">@dimen/calc_button_margin</item> <item name="android:minHeight">48dp</item> <item name="android:minWidth">48dp</item> 

<item name="android:insetTop">0dp</item> 

<item name="android:insetBottom">0dp</item> 

- <item name="android:textSize">@dimen/calc_button_text_size</item> 

- </style> 

<style name="Widget.Calculator.Button.Function"> 

<item name="backgroundTint">?attr/colorSecondaryContainer</item> <item name="android:textColor">?attr/colorOnSecondaryContainer</item> <item name="iconTint">?attr/colorOnSecondaryContainer</item> </style> 

<style name="Widget.Calculator.Button.Operator"> 

<item name="backgroundTint">?attr/colorPrimaryContainer</item> <item name="android:textColor">?attr/colorOnPrimaryContainer</item> </style> </resources> 

33 

Android Mobile Programming  ·  Session 2 

<!-- End of page 33 -->

---

**E X E R C I S E** 

## **The task and the starter project** 

### **The task** 

Display: expression on top, result below Keys: 0 to 9, point, + − × ÷, =, C, delete 2 + 3 × 4 gives 14 Errors such as division by zero: message, no crash 


![](session-02-assets/session-02.pdf-0034-04.png)


### **Starter project** 

On the LMS; package vn.edu.course.calculator Empty Views Activity, Java, minimum API 26 Or create it yourself from the template 

34 

Android Mobile Programming  ·  Session 2 

<!-- End of page 34 -->

---

**E X E R C I S E** 

## **Acceptance checklist** 

Full keypad; display shows expression and result 

Invalid input shows an error message, no crash 

All text in values and values-vi 


![](session-02-assets/session-02.pdf-0035-05.png)


Precedence works: 2 + 3 × 4 gives 14 

ConstraintLayout with GridLayout; View Binding, no findViewById 

Expression and result survive rotation 

35 

Android Mobile Programming  ·  Session 2 

<!-- End of page 35 -->

---

**E X E R C I S E** 

## **Time plan and stretch tasks** 


![](session-02-assets/session-02.pdf-0036-02.png)


|**Milestone**|**Time**|
|---|---|
|1 Setup and 2 Layout|3 + 12 min|
|3 String resources|5 min|
|4 Clicks and input rules|10 min|
|5 Evaluation with precedence|10 min|
|6 Rotation|5 min|
|Stretch: landscape keys, history menu|After the core|



Behind schedule? Keep going in order; finish at home and submit before Session 4 

36 

Android Mobile Programming  ·  Session 2 

<!-- End of page 36 -->

---

**E X E R C I S E** 

## **Code review checklist** 

No findViewById; one render() updates the display 

Keys are 0dp with weights, at least 48dp 

State saved in onSaveInstanceState, restored after binding 


![](session-02-assets/session-02.pdf-0037-05.png)


No hard-coded text; Vietnamese with diacritics 

Symbol keys have content descriptions 

Small commits with clear messages 

37 

Android Mobile Programming  ·  Session 2 

<!-- End of page 37 -->

---

**E X E R C I S E** 

## **Summary and before Session 3** 

Views form a tree; keep it flat with ConstraintLayout 

Resources plus qualifiers: languages, dark theme, landscape, tablets 

Before Session 4: finish the Calculator and submit it on the LMS 


![](session-02-assets/session-02.pdf-0038-05.png)


View Binding gives typed access to every view with an ID 

Menus in res/menu; content descriptions, 48dp, contrast 

Read: Intents, Fragments, Navigation, RecyclerView guides 

38 

Android Mobile Programming  ·  Session 2 

<!-- End of page 38 -->

---

