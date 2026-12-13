
![](session-03-assets/session-03.pdf-0001-00.png)



![](session-03-assets/session-03.pdf-0001-01.png)


**A N D R O I D M O B I L E P R O G R A M M I N G** 

# **Session 3: Components, navigation and lists** 

Bang Nguyen · Senior Solution Architect · FPT Software 

<!-- End of page 1 -->

---

**R E V I E W** 


![](session-03-assets/session-03.pdf-0002-01.png)



![](session-03-assets/session-03.pdf-0002-02.png)


# **Review** 

Session 2: User interface design with Views Questions on the reading 

2 

<!-- End of page 2 -->

---

**R E V I E W** 

## **Session 2 recap** 

Views and ViewGroups: measure, layout, then draw 

View Binding replaces findViewById Menus, content descriptions and 48 dp touch targets 


![](session-03-assets/session-03.pdf-0003-04.png)


ConstraintLayout keeps the hierarchy flat 

Strings in English and Vietnamese; dark theme from resources 

Rotation re-creates the activity: did your expression survive? 

3 

Android Mobile Programming  ·  Session 3 

<!-- End of page 3 -->

---

**R E V I E W** 

## **Today: from one screen to many** 


![](session-03-assets/session-03.pdf-0004-02.png)


Part 1: intents, fragments, the Navigation component Part 2: RecyclerView, ListAdapter, Material Design 3 Part 3: both demos, then the Food Review list and detail exercise Individual exercise released today; this is its start 


![](session-03-assets/session-03.pdf-0004-04.png)


4 

Android Mobile Programming  ·  Session 3 

<!-- End of page 4 -->

---

**P A R T 1** 


![](session-03-assets/session-03.pdf-0005-01.png)



![](session-03-assets/session-03.pdf-0005-02.png)


**Components and navigation** Intents · Intent filters · Activity Result API Fragments · Back stack · Navigation component 

**01** 

5 

<!-- End of page 5 -->

---

**L E C T U R E 1** 

## **Intents: how components talk** 


![](session-03-assets/session-03.pdf-0006-02.png)


An intent is a message asking the system to start a component Explicit: names the target class, used inside your app Implicit: describes an action, the system finds a handler Extras carry small data: ids, strings, numbers Pass ids, not whole objects; bundles have a size limit 


![](session-03-assets/session-03.pdf-0006-04.png)


6 

Android Mobile Programming  ·  Session 3 

<!-- End of page 6 -->

---

**L E C T U R E 1** 

## **Explicit intents and extras** 

Top: the About item of the options menu in MainActivity The target class is named, so no matching happens Extras: putExtra in, getIntExtra out, with a default 


![](session-03-assets/session-03.pdf-0007-03.png)


java 

if (id == R.id.action_about) { int count = viewModel.getCurrentState().getHistory().size(); startActivity(new Intent(this, AboutActivity.class) .putExtra(AboutActivity.EXTRA_COUNT, count)); return true; } public class AboutActivity extends AppCompatActivity { public static final String EXTRA_COUNT = "vn.edu.course.calculator.COUNT"; @Override protected void onCreate(Bundle savedInstanceState) { super.onCreate(savedInstanceState); ActivityAboutBinding binding = ActivityAboutBinding.inflate(getLayoutInflater()); setContentView(binding.getRoot()); int count = getIntent().getIntExtra(EXTRA_COUNT, 0); binding.summary.setText(getString(R.string.about_text, count)); } } 

7 

Android Mobile Programming  ·  Session 3 

<!-- End of page 7 -->

---

**L E C T U R E 1** 

## **Implicit intents: share and a help page** 


![](session-03-assets/session-03.pdf-0008-02.png)


Action plus data or type; the system picks the app 

The chooser always resolves; other intents may not Catch ActivityNotFoundException and tell the user 

private void shareResult(HistoryEntry entry) { String text = getString(R.string.share_text, entry.getExpression(), entry.getResult()); Intent send = new Intent(Intent.ACTION_SEND) .setType("text/plain") .putExtra(Intent.EXTRA_TEXT, text); startActivity(Intent.createChooser(send, null)); } 

private void openHelp() { Uri page = Uri.parse(getString(R.string.help_url)); try { 

java 

startActivity(new Intent(Intent.ACTION_VIEW, page)); } catch (ActivityNotFoundException e) { showMessage(R.string.no_browser); 

} 

} 

8 

Android Mobile Programming  ·  Session 3 

<!-- End of page 8 -->

---

**L E C T U R E 1** 

## **Intent filters and how matching works** 


![](session-03-assets/session-03.pdf-0009-02.png)


**How the system matches** 

An <intent-filter> declares action, category and data The intent must pass all three tests startActivity adds CATEGORY_DEFAULT; filters must list it 

**Rules for target SDK 30 and later** 

Package visibility hides most other apps resolveActivity() may return null for a valid handler Components with filters must set android:exported 

**Start the intent and catch the exception instead of pre-checking** 

9 

Android Mobile Programming  ·  Session 3 

<!-- End of page 9 -->

---

**L E C T U R E 1** 

## **Getting a result back: Activity Result API** 


![](session-03-assets/session-03.pdf-0010-02.png)


Register a contract once, in a field initializer Launch it later, for example from a click 

The callback also runs after rotation or process death 

public class HistoryFragment extends Fragment { private CalculatorViewModel viewModel; private final ActivityResultLauncher<String> exportHistory = registerForActivityResult( new ActivityResultContracts.CreateDocument("text/plain"), this::writeHistory); private void writeHistory(@Nullable Uri uri) { if (uri == null) return; _// the user backed out of the picker_ String text = HistoryText.toText( viewModel.getCurrentState().getHistory()); try (OutputStream out = requireContext() .getContentResolver().openOutputStream(uri)) { out.write(text.getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { showMessage(R.string.export_failed); } } private void onExportClicked() { exportHistory.launch("calculator-history.txt"); } } 


![](session-03-assets/session-03.pdf-0010-06.png)


<!-- Start of picture text -->
java<br><!-- End of picture text -->

10 

Android Mobile Programming  ·  Session 3 

<!-- End of page 10 -->

---

**L E C T U R E 1** 

## **Fragments and their two lifecycles** 


![](session-03-assets/session-03.pdf-0011-02.png)


A fragment is a reusable part of a screen inside an activity The fragment and its view have separate lifecycles On the back stack: the view is destroyed, the fragment lives Observe UI with getViewLifecycleOwner(), not the fragment itself 


![](session-03-assets/session-03.pdf-0011-04.png)


11 

Android Mobile Programming  ·  Session 3 

<!-- End of page 11 -->

---

**L E C T U R E 1** 

## **View Binding in a fragment** 

Pass the layout to the Fragment constructor 

Bind in onViewCreated, clear in onDestroyView Never use binding after the view is gone 


![](session-03-assets/session-03.pdf-0012-04.png)



![](session-03-assets/session-03.pdf-0012-05.png)


<!-- Start of picture text -->
java<br><!-- End of picture text -->

public class HistoryFragment extends Fragment { _// Valid only between onViewCreated and onDestroyView_ private FragmentHistoryBinding binding; public HistoryFragment() { super(R.layout.fragment_history); } @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) { super.onViewCreated(view, savedInstanceState); binding = FragmentHistoryBinding.bind(view); binding.export.setOnClickListener(v -> onExportClicked()); } @Override public void onDestroyView() { super.onDestroyView(); binding = null; } } 

12 

Android Mobile Programming  ·  Session 3 

<!-- End of page 12 -->

---

**L E C T U R E 1** 

## **Fragment transactions and the back stack** 


![](session-03-assets/session-03.pdf-0013-02.png)


A transaction adds, replaces or removes fragments addToBackStack makes Back undo the transaction This is what Navigation writes for you 

java 

_// Without Navigation: show the detail screen by hand_ private void showDetail(long entryId) { Bundle args = new Bundle(); args.putLong("entryId", entryId); getParentFragmentManager().beginTransaction() .setReorderingAllowed(true) .replace(R.id.fragment_container, HistoryDetailFragment.class, args) .addToBackStack("detail") .commit(); } _// Back: the FragmentManager pops "detail", // and HistoryFragment builds a new view_ 

13 

Android Mobile Programming  ·  Session 3 

<!-- End of page 13 -->

---

**L E C T U R E 1** 

## **Dynamic and multi-pane UIs** 

Phone: list and detail are two screens 

Tablet or landscape: both panes side by side 

Pick the layout with the sw600dp qualifier 

SlidingPaneLayout switches between the two automatically 


![](session-03-assets/session-03.pdf-0014-06.png)



![](session-03-assets/session-03.pdf-0014-07.png)


14 

Android Mobile Programming  ·  Session 3 

<!-- End of page 14 -->

---

**L E C T U R E 1** 

## **The navigation graph** 

Destinations: the screens; actions: the arrows between them Arguments are declared on the destination, with a type A NavHostFragment in the activity shows the current one 


![](session-03-assets/session-03.pdf-0015-03.png)


xml 

#### <navigation 

xmlns:android="http://schemas.android.com/apk/res/android" xmlns:app="http://schemas.android.com/apk/res-auto" android:id="@+id/nav_graph" app:startDestination="@id/calculatorFragment"> <fragment android:id="@+id/calculatorFragment" android:name="vn.edu.course.calculator.CalculatorFragment" /> <fragment android:id="@+id/historyFragment" android:name="vn.edu.course.calculator.HistoryFragment"> <action android:id="@+id/action_history_to_detail" app:destination="@id/historyDetailFragment" /> </fragment> <fragment android:id="@+id/historyDetailFragment" android:name="vn.edu.course.calculator.HistoryDetailFragment"> <argument android:name="entryId" app:argType="long" /> </fragment> 

</navigation> 

15 

Android Mobile Programming  ·  Session 3 

<!-- End of page 15 -->

---

**L E C T U R E 1** 

## **Navigating with Safe Args** 

The Safe Args plugin generates Directions and Args classes A wrong argument type is a compile error, not a crash The detail screen looks the entry up by id 

In Kotlin: private val args: HistoryDetailFragmentArgs by navArgs() 


![](session-03-assets/session-03.pdf-0016-04.png)


java 

_// HistoryFragment_ private void openDetail(long entryId) { NavDirections action = HistoryFragmentDirections .actionHistoryToDetail(entryId); NavHostFragment.findNavController(this).navigate(action); } _// HistoryDetailFragment_ @Override public void onViewCreated(@NonNull View view, Bundle savedInstanceState) { super.onViewCreated(view, savedInstanceState); binding = FragmentHistoryDetailBinding.bind(view); long id = HistoryDetailFragmentArgs .fromBundle(requireArguments()).getEntryId(); HistoryEntry entry = new ViewModelProvider(requireActivity()) .get(CalculatorViewModel.class).entryById(id); binding.expression.setText(entry.getExpression()); binding.result.setText(entry.getResult()); binding.share.setOnClickListener(v -> shareResult(entry)); } 

16 

Android Mobile Programming  ·  Session 3 

<!-- End of page 16 -->

---

**L E C T U R E 1** 

## **App bar and bottom navigation** 


![](session-03-assets/session-03.pdf-0017-02.png)


The toolbar shows the destination label and an Up arrow Top-level destinations show no Up arrow Bottom navigation: menu item ids equal destination ids 

public class MainActivity extends AppCompatActivity { private ActivityMainBinding binding; @Override protected void onCreate(Bundle savedInstanceState) { super.onCreate(savedInstanceState); binding = ActivityMainBinding.inflate(getLayoutInflater()); setContentView(binding.getRoot()); NavHostFragment navHost = (NavHostFragment) getSupportFragmentManager().findFragmentById(R.id.nav_host); NavController navController = navHost.getNavController(); AppBarConfiguration config = new AppBarConfiguration.Builder( R.id.calculatorFragment, R.id.historyFragment).build(); NavigationUI.setupWithNavController( binding.toolbar, navController, config); NavigationUI.setupWithNavController( binding.bottomNav, navController); } } 

java 

17 

Android Mobile Programming  ·  Session 3 

<!-- End of page 17 -->

---


![](session-03-assets/session-03.pdf-0018-00.png)



![](session-03-assets/session-03.pdf-0018-01.png)


**A N D R O I D M O B I L E P R O G R A M M I N G** 

**Break: 10 minutes** 

<!-- End of page 18 -->

---

**P A R T 2** 


![](session-03-assets/session-03.pdf-0019-01.png)



![](session-03-assets/session-03.pdf-0019-02.png)


**Lists and Material Design** RecyclerView · Adapters and ViewHolders · ListAdapter and DiffUtil Material 3 theming and components · Case study · Quiz 

**02** 

19 

<!-- End of page 19 -->

---

**L E C T U R E 2** 

## **Why RecyclerView replaced ListView and GridView** 


![](session-03-assets/session-03.pdf-0020-02.png)


**ListView and GridView** 

Two separate widgets for list and grid ViewHolder pattern optional, often skipped 

### **RecyclerView** 

One widget; the layout manager decides the arrangement 

ViewHolder required, so views are always reused 

Whole-list refresh; no built-in item animations 

Item-level updates with animations and DiffUtil 

**New code uses RecyclerView; ListView is legacy** 

20 

Android Mobile Programming  ·  Session 3 

<!-- End of page 20 -->

---

**L E C T U R E 2** 

## **RecyclerView: the moving parts** 


![](session-03-assets/session-03.pdf-0021-02.png)


Adapter: creates ViewHolders and binds data to them ViewHolder: one row's views, reused for other items LinearLayoutManager: vertical or horizontal list GridLayoutManager: columns, span count from resources Off-screen rows go to a pool and come back rebound 


![](session-03-assets/session-03.pdf-0021-04.png)


21 

Android Mobile Programming  ·  Session 3 

<!-- End of page 21 -->

---

**L E C T U R E 2** 

## **HistoryAdapter with ListAdapter** 


![](session-03-assets/session-03.pdf-0022-02.png)


ListAdapter holds the list and diffs updates for you Create: inflate the row's binding once 

Bind: fill a recycled holder with one item 

java public class HistoryAdapter extends ListAdapter<HistoryEntry, HistoryViewHolder> { public interface OnEntryClickListener { void onEntryClick(@NonNull HistoryEntry entry); } private final OnEntryClickListener onClick; public HistoryAdapter(@NonNull OnEntryClickListener onClick) { super(new HistoryDiff()); this.onClick = onClick; } @NonNull @Override public HistoryViewHolder onCreateViewHolder(ViewGroup parent, int type) { ItemHistoryBinding binding = ItemHistoryBinding.inflate( LayoutInflater.from(parent.getContext()), parent, false); return new HistoryViewHolder(binding, onClick); } @Override public void onBindViewHolder(HistoryViewHolder holder, int position) { holder.bind(getItem(position)); } } 

22 

Android Mobile Programming  ·  Session 3 

<!-- End of page 22 -->

---

**L E C T U R E 2** 

## **ViewHolder, click handling and DiffUtil** 


![](session-03-assets/session-03.pdf-0023-02.png)


Bind sets every field: holders are reused 

Same item: compare ids; same contents: equals() The click passes the item to the fragment's listener In Kotlin: a data class writes equals(), so a == b is enough 

public class HistoryViewHolder extends RecyclerView.ViewHolder { private final ItemHistoryBinding binding; private final HistoryAdapter.OnEntryClickListener onClick; _// ... constructor stores both and passes binding.getRoot() to super_ void bind(HistoryEntry entry) { binding.expression.setText(entry.getExpression()); binding.result.setText(entry.getResult()); binding.time.setText(DateUtils.getRelativeTimeSpanString( entry.getAt().toEpochMilli())); binding.getRoot().setOnClickListener( v -> onClick.onEntryClick(entry)); } 

} class HistoryDiff extends DiffUtil.ItemCallback<HistoryEntry> { @Override public boolean areItemsTheSame( @NonNull HistoryEntry a, @NonNull HistoryEntry b) { return a.getId() == b.getId(); } @Override public boolean areContentsTheSame( @NonNull HistoryEntry a, @NonNull HistoryEntry b) { return a.equals(b); } } 

java 

23 

Android Mobile Programming  ·  Session 3 

<!-- End of page 23 -->

---

**L E C T U R E 2** 

## **Wiring the list in HistoryFragment** 


![](session-03-assets/session-03.pdf-0024-02.png)


Create the adapter with the click callback 

Column count comes from a resource: 1 on phones, 2 on tablets 

Each new history list goes to submitList; DiffUtil animates In Kotlin: collect a StateFlow inside repeatOnLifecycle(STARTED ) 

java 

@Override 

public void onViewCreated(@NonNull View view, Bundle savedInstanceState) { super.onViewCreated(view, savedInstanceState); binding = FragmentHistoryBinding.bind(view); HistoryAdapter adapter = 

new HistoryAdapter(entry -> openDetail(entry.getId())); int columns = getResources().getInteger(R.integer.history_columns); binding.historyList.setLayoutManager( new GridLayoutManager(requireContext(), columns)); binding.historyList.setAdapter(adapter); 

viewModel.getState().observe(getViewLifecycleOwner(), state -> adapter.submitList(state.getHistory())); binding.clear.setOnClickListener(v -> clearHistory()); } 

24 

Android Mobile Programming  ·  Session 3 

<!-- End of page 24 -->

---

**L E C T U R E 2** 

## **Material Design 3: principles and theming** 


![](session-03-assets/session-03.pdf-0025-02.png)


Personal, adaptive and accessible by default 

Color roles: colorPrimary, colorSurface, colorOnPrimary 

Dynamic color from the wallpaper on Android 12 and later 

Type scale and shape scale instead of fixed sizes 

One app theme, inheriting from Material3 DayNight 

Use theme attributes, never hard-coded hex values 

25 

Android Mobile Programming  ·  Session 3 

<!-- End of page 25 -->

---

**L E C T U R E 2** 

## **Material components in the Calculator** 


![](session-03-assets/session-03.pdf-0026-02.png)


|**Component**|**Calculator use**|**Class**|
|---|---|---|
|Card|One calculation per history row|MaterialCardView|
|Extended FAB|Export on the history screen|ExtendedFloatingActionButton|
|Dialog|Choose the number of decimal places|MaterialAlertDialogBuilder|
|Snackbar|"History cleared", with Undo|Snackbar|
|Tabs|Today and earlier calculations|TabLayout|
|Navigation bar|Calculator and History|BottomNavigationView|



26 

Android Mobile Programming  ·  Session 3 

<!-- End of page 26 -->

---

**L E C T U R E 2** 

## **Case study: from a tap to the share sheet** 


![](session-03-assets/session-03.pdf-0027-02.png)


The ViewHolder only reports the tap 

The fragment decides: navigate with an id 

The detail screen looks up its own data 

Leaving the app goes through an implicit intent 


![](session-03-assets/session-03.pdf-0027-07.png)


27 

Android Mobile Programming  ·  Session 3 

<!-- End of page 27 -->

---

**L E C T U R E 2** 

## **Quiz: five questions** 

- Q1. Why can resolveActivity() return null on API 30 and later? 

- Q3. A bottom navigation tab does nothing. Likely cause? 


![](session-03-assets/session-03.pdf-0028-04.png)


Q2. Detail replaces the list: which list callbacks run? 

   - Q4. submitList() on the same, changed list: what happens? 

- Q5. Undo for a cleared history: Snackbar or dialog? 

28 

Android Mobile Programming  ·  Session 3 

<!-- End of page 28 -->

---


![](session-03-assets/session-03.pdf-0029-00.png)



![](session-03-assets/session-03.pdf-0029-01.png)


**P A R T 3** 

**Calculator demos and exercise** Demo 1: share, copy, help and export · Demo 2: list, detail and navigation · Calculator code 

**03** 

Exercise: Food Review list and detail · Chat app technique samples 

29 

<!-- End of page 29 -->

---

**E X E R C I S E** 

## **Demo 1: share, copy, help and export** 

Open About: explicit intent with an extra 

Tap Copy: the result is on the clipboard 

Remove the try: watch the crash in Logcat 


![](session-03-assets/session-03.pdf-0030-05.png)


Tap Share on a calculation: system chooser, pick Messages 

Tap Help with no handler: Snackbar, no crash 

Export history: file picker, then the callback writes it 

30 

Android Mobile Programming  ·  Session 3 

<!-- End of page 30 -->

---

**E X E R C I S E** 

## **Calculator code: Gradle for Navigation and Safe Args** 


![](session-03-assets/session-03.pdf-0031-02.png)


Catalog entries: copy them from the Food Review starter 

Root build.gradle.kts: alias(libs.plugins.naviga tion.safeargs) apply false 

Sync, then Build > Rebuild Project for Directions and Args 

kotlin 

_// app/build.gradle.kts_ plugins { 

alias(libs.plugins.android.application) alias(libs.plugins.navigation.safeargs) 

} 

dependencies { 

_// ... the Session 2 dependencies stay as they are_ implementation(libs.androidx.fragment) implementation(libs.androidx.navigation.fragment) implementation(libs.androidx.navigation.ui) implementation(libs.androidx.recyclerview) 

} 

31 

Android Mobile Programming  ·  Session 3 

<!-- End of page 31 -->

---

**E X E R C I S E** 

## **Calculator code: the host layout** 

res/layout/activity_main. xml: toolbar, host, bottom bar defaultNavHost: the host handles the system Back button Tab items in res/menu/bottom_nav.xml use @id/calculatorFragment and @id/historyFragment 

##### <LinearLayout 

xmlns:android="http://schemas.android.com/apk/res/android" xmlns:app="http://schemas.android.com/apk/res-auto" android:id="@+id/root" android:layout_width="match_parent" android:layout_height="match_parent" android:orientation="vertical"> <com.google.android.material.appbar.MaterialToolbar android:id="@+id/toolbar" android:layout_width="match_parent" android:layout_height="?attr/actionBarSize" /> <androidx.fragment.app.FragmentContainerView android:id="@+id/nav_host" android:name="androidx.navigation.fragment.NavHostFragment" android:layout_width="match_parent" android:layout_height="0dp" android:layout_weight="1" app:defaultNavHost="true" app:navGraph="@navigation/nav_graph" /> <com.google.android.material.bottomnavigation.BottomNavigationView android:id="@+id/bottom_nav" android:layout_width="match_parent" android:layout_height="wrap_content" app:menu="@menu/bottom_nav" /> 


![](session-03-assets/session-03.pdf-0032-05.png)


xml 

</LinearLayout> 

32 

Android Mobile Programming  ·  Session 3 

<!-- End of page 32 -->

---

**E X E R C I S E** 

## **Demo 2: list, detail and navigation** 

Show the graph in the Navigation Editor, then the XML 

Clear, then Undo: rows animate out and back 

Switch tabs: each tab keeps its own back stack 


![](session-03-assets/session-03.pdf-0033-05.png)


Scroll the list: watch create and bind counts in Logcat 

Tap an entry, press Back: scroll position is kept 

Rotate on the detail screen: the argument survives 

33 

Android Mobile Programming  ·  Session 3 

<!-- End of page 33 -->

---

**E X E R C I S E** 

## **Calculator code: one history row** 

item_history.xml, inflated by HistoryAdapter Ids expression, result, time match the ViewHolder 

<com.google.android.material.card.MaterialCardView xmlns:android="http://schemas.android.com/apk/res/android" style="@style/Widget.Material3.CardView.Elevated" android:layout_width="match_parent" android:layout_height="wrap_content" android:layout_margin="8dp" android:clickable="true" android:focusable="true"> <LinearLayout android:layout_width="match_parent" android:layout_height="wrap_content" android:orientation="vertical" android:padding="16dp"> <TextView android:id="@+id/expression" android:layout_width="wrap_content" android:layout_height="wrap_content" android:textAppearance="?attr/textAppearanceBodyLarge" /> <TextView android:id="@+id/result" android:layout_width="wrap_content" android:layout_height="wrap_content" android:textAppearance="?attr/textAppearanceTitleLarge" /> <TextView android:id="@+id/time" android:layout_width="wrap_content" android:layout_height="wrap_content" android:textAppearance="?attr/textAppearanceBodySmall" /> </LinearLayout> 

Clickable and focusable: ripple, keyboard and TalkBack 


![](session-03-assets/session-03.pdf-0034-05.png)



![](session-03-assets/session-03.pdf-0034-06.png)


<!-- Start of picture text -->
xml<br><!-- End of picture text -->

</com.google.android.material.card.MaterialCardView> 

34 

Android Mobile Programming  ·  Session 3 

<!-- End of page 34 -->

---

**E X E R C I S E** 

## **Calculator code: Clear with Undo, and Copy** 


![](session-03-assets/session-03.pdf-0035-02.png)


Clear first, then offer Undo with the old list Copy uses the clipboard, not an intent onRestoreHistory is one line in CalculatorViewModel 

_// HistoryFragment_ private void clearHistory() { List<HistoryEntry> removed = viewModel.getCurrentState().getHistory(); viewModel.onClearHistory(); Snackbar.make(binding.getRoot(), R.string.history_cleared, Snackbar.LENGTH_LONG) .setAction(R.string.undo, v -> viewModel.onRestoreHistory(removed)) .show(); } 

java 

_// HistoryDetailFragment_ private void copyResult(HistoryEntry entry) { ClipboardManager clipboard = requireContext() .getSystemService(ClipboardManager.class); clipboard.setPrimaryClip( ClipData.newPlainText("result", entry.getResult())); if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) { showMessage(R.string.copied); _// 13 and later confirm it_ } } 

35 

Android Mobile Programming  ·  Session 3 

<!-- End of page 35 -->

---

**E X E R C I S E** 

## **Task: Food Review list and detail** 

Show the starter's sample restaurants in a RecyclerView 

Tap a card: open a detail fragment through Navigation 


![](session-03-assets/session-03.pdf-0036-04.png)


ListAdapter with DiffUtil and a Material card per row 

Pass only the restaurant id, with Safe Args 

A Call button opens the dialler with an implicit intent 

36 

Android Mobile Programming  ·  Session 3 

<!-- End of page 36 -->

---

**E X E R C I S E** 

## **The starter project** 


![](session-03-assets/session-03.pdf-0037-02.png)


|**Part**|**What you get**|
|---|---|
|Data|Restaurantclass and a hard-coded sample list|
|Activity|MainActivitywith aNavHostFragment|
|Graph|nav_graph.xmlwith the list destination only|
|Layouts|List and detail screens to complete|
|Resources|Strings in English and Vietnamese|
|Build|Navigation, Material 3 and Safe Args added|



37 

Android Mobile Programming  ·  Session 3 

<!-- End of page 37 -->

---

**E X E R C I S E** 

## **Acceptance checklist** 

Rows show name, cuisine and district in Material cards 

Tap opens the detail; Back returns to the same scroll position 

Call opens the dialler with the number; no permission added 


![](session-03-assets/session-03.pdf-0038-05.png)


The list updates through submitList, not notifyDataSetChanged() 

Detail reads the id with Safe Args and shows that restaurant 

Rotation keeps the detail screen; all text in both languages 

38 

Android Mobile Programming  ·  Session 3 

<!-- End of page 38 -->

---

**E X E R C I S E** 

## **Chat app sample: tap a row, pass only the id** 


![](session-03-assets/session-03.pdf-0039-02.png)


The adapter reports the tap; the list fragment navigates Pass the id, never the whole Conversation 

The detail screen looks the item up by that id 

java 

_// ConversationListFragment.onViewCreated_ ConversationAdapter adapter = new ConversationAdapter( c -> openConversation(c.getId())); binding.conversationList.setAdapter(adapter); private void openConversation(String conversationId) { NavHostFragment.findNavController(this).navigate( ConversationListFragmentDirections .actionListToDetail(conversationId)); } _// ConversationDetailFragment.onViewCreated_ String id = ConversationDetailFragmentArgs .fromBundle(requireArguments()).getConversationId(); Conversation c = SampleConversations.findById(id); binding.title.setText(c.getName()); 

39 

Android Mobile Programming  ·  Session 3 

<!-- End of page 39 -->

---

**E X E R C I S E** 

## **Chat app sample: call a contact from the detail screen** 


![](session-03-assets/session-03.pdf-0040-02.png)


ACTION_DIAL with a tel: Uri opens the dialler, number filled in No permission needed: the user still taps Call Catch ActivityNotFoundException: not every device has a dialler 

java 

_// ConversationDetailFragment, one-to-one chat_ Contact contact = conversation.getContact(); binding.call.setOnClickListener(v -> dial(contact.getPhone())); private void dial(String phone) { Intent intent = new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null)); try { startActivity(intent); } catch (ActivityNotFoundException e) { Snackbar.make(binding.getRoot(), R.string.no_dialler, Snackbar.LENGTH_SHORT).show(); } } _// Not ACTION_CALL: it calls at once and needs CALL_PHONE_ 

40 

Android Mobile Programming  ·  Session 3 

<!-- End of page 40 -->

---

**E X E R C I S E** 

## **Stretch task and hands-on time** 

**Stretch: bottom navigation** 

Two tabs: Restaurants and Favourites Menu item ids equal destination ids Favourites kept in memory for today 


![](session-03-assets/session-03.pdf-0041-04.png)


### **While you work** 

Core task first, stretch second Stuck for 10 minutes? Raise your hand 

**Code review on the projector at 2:50** 

41 

Android Mobile Programming  ·  Session 3 

<!-- End of page 41 -->

---

**E X E R C I S E** 

## **Code review checklist** 

View Binding only; binding cleared in onDestroyView 

areItemsTheSame compares ids; contents use equality 

ACTION_DIAL, with ActivityNotFoundException handled 


![](session-03-assets/session-03.pdf-0042-05.png)


The adapter reports clicks; the fragment navigates 

Arguments carry an id, not a whole Restaurant 

No hard-coded text; icon buttons have content descriptions 

42 

Android Mobile Programming  ·  Session 3 

<!-- End of page 42 -->

---

**E X E R C I S E** 

## **Summary and before Session 4** 

### **Today** 

Intents start components and carry ids 

Fragments: the view dies before the fragment Navigation graph with Safe Args, toolbar, bottom bar RecyclerView with ListAdapter, DiffUtil and Material 3 


![](session-03-assets/session-03.pdf-0043-05.png)


### **Before Session 4** 

Finish the core task and push it to Git Read the Session 4 pages on architecture and Room 

Submit the Calculator on the LMS before Session 4 

Food Review: due date on the LMS 

**Individual exercise released today; today's code is its base** 

43 

Android Mobile Programming  ·  Session 3 

<!-- End of page 43 -->

---

