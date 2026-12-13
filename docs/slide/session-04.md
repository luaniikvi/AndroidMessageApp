
![](session-04-assets/session-04.pdf-0001-00.png)



![](session-04-assets/session-04.pdf-0001-01.png)


**A N D R O I D M O B I L E P R O G R A M M I N G** 

# **Session 4: App architecture and local data** 

Bang Nguyen · Senior Solution Architect · FPT Software 

<!-- End of page 1 -->

---

**R E V I E W** 


![](session-04-assets/session-04.pdf-0002-01.png)



![](session-04-assets/session-04.pdf-0002-02.png)


# **Review** 

Session 3: components, navigation and lists 

Calculator assignment has closed; no late submissions 

2 

<!-- End of page 2 -->

---

**R E V I E W** 

## **Where the Calculator stands** 

**Session 3 gave us** 

Keypad backed by CalculatorViewModel and SavedStateHandle 

HistoryFragment with RecyclerView, ListAdapter and DiffUtil "Share" and "Copy" for a result 


![](session-04-assets/session-04.pdf-0003-05.png)


### **What still breaks** 

History lives in memory and the saved-state Bundle 

Close the app and the history is gone No settings saved, no way to group calculations 

**Today: give the app layers and a database** 

3 

Android Mobile Programming  ·  Session 4 

<!-- End of page 3 -->

---

**P A R T 1** 

**01** 


![](session-04-assets/session-04.pdf-0004-02.png)



![](session-04-assets/session-04.pdf-0004-03.png)


**Architecture and asynchronous code** Why architecture · Layers and UDF · MVVM and LiveData Main thread and ANRs · Executors · LiveData 

4 

<!-- End of page 4 -->

---

**L E C T U R E 1** 

## **Why architecture matters on mobile** 


![](session-04-assets/session-04.pdf-0005-02.png)


|**Problem**|**What happens**|**Where it is handled**|
|---|---|---|
|Configuration change|Activity and fragments re-created|ViewModel|
|Process death|App killed in the background|SavedStateHandle, Room|
|Slow work on main thread|Frozen UI, then an ANR|Executors|
|Logic inside fragments|Hard to test and reuse|Layers, repository|



Separation of concerns: each class has one reason to change 

5 

Android Mobile Programming  ·  Session 4 

<!-- End of page 5 -->

---

**L E C T U R E 1** 

## **The recommended app architecture** 

UI layer: fragments render, ViewModels hold screen state Data layer: repositories expose data, hide its source 

Arrows point down: UI depends on data, never reverse 

Repository is the single source of truth for history 

Optional domain layer: skipped in this course 


![](session-04-assets/session-04.pdf-0006-06.png)



![](session-04-assets/session-04.pdf-0006-07.png)


6 

Android Mobile Programming  ·  Session 4 

<!-- End of page 6 -->

---

**L E C T U R E 1** 

## **Single source of truth and UDF** 


![](session-04-assets/session-04.pdf-0007-02.png)


State flows down: repository, ViewModel, fragment Events flow up: tap, ViewModel function, repository call No screen changes the history directly 

Every change returns to the screen as new state 


![](session-04-assets/session-04.pdf-0007-05.png)


7 

Android Mobile Programming  ·  Session 4 

<!-- End of page 7 -->

---

**L E C T U R E 1** 

## **ViewModel exposes UI state as LiveData** 


![](session-04-assets/session-04.pdf-0008-02.png)


One immutable UI state class per screen 

MediatorLiveData turns the repository's LiveData into UI state 

Survives rotation; cleared when the screen is gone for good In Kotlin: stateIn(viewModelScope, WhileSubscribed(5_000), ...) 

public class CalculatorViewModel extends ViewModel { private final HistoryRepository repository; private final Executor ioExecutor; private final MediatorLiveData<HistoryUiState> historyState = new MediatorLiveData<>(); 

public CalculatorViewModel(SavedStateHandle savedState, HistoryRepository repository, Executor ioExecutor) { _// ... keypad state from SavedStateHandle, as before_ this.repository = repository; this.ioExecutor = ioExecutor; historyState.setValue(HistoryUiState.LOADING); historyState.addSource(repository.observeHistory(), items -> historyState.setValue(new HistoryUiState(false, items))); } public LiveData<HistoryUiState> getHistoryState() { return historyState; } } 

java 

8 

Android Mobile Programming  ·  Session 4 

<!-- End of page 8 -->

---

**L E C T U R E 1** 

## **Observing state in the fragment** 


![](session-04-assets/session-04.pdf-0009-02.png)


Observe with the view's lifecycle, not the fragment's LiveData delivers only while the view is started 

java 

@Override public void onViewCreated(@NonNull View view, Bundle savedInstanceState) { super.onViewCreated(view, savedInstanceState); FragmentHistoryBinding binding = FragmentHistoryBinding.bind(view); HistoryAdapter adapter = new HistoryAdapter(viewModel::onHistorySelected); binding.historyList.setAdapter(adapter); 

The observer is removed when the view is destroyed 

Rendering is one place: state in, views out 

viewModel.getHistoryState().observe(getViewLifecycleOwner(), ui -> { binding.progress.setVisibility( ui.isLoading() ? View.VISIBLE : View.GONE); binding.emptyText.setVisibility( !ui.isLoading() && ui.getItems().isEmpty() ? View.VISIBLE : View.GONE); adapter.submitList(ui.getItems()); }); } 

9 

Android Mobile Programming  ·  Session 4 

<!-- End of page 9 -->

---

**L E C T U R E 1** 

## **The main-thread rule and ANRs** 

One main thread draws the UI and handles input 

No response to input in 5 seconds: ANR dialog Room on the main thread: IllegalStateException by default 


![](session-04-assets/session-04.pdf-0010-04.png)


At 60 Hz each frame has about 16 ms 

Network on the main thread: NetworkOnMainThreadException 

Rule: never block the main thread; move slow work off it 

10 

Android Mobile Programming  ·  Session 4 

<!-- End of page 10 -->

---

**L E C T U R E 1** 

## **Background threads with executors** 


![](session-04-assets/session-04.pdf-0011-02.png)


ExecutorService: background threads that run Runnable tasks execute() returns at once; the task runs later postValue() hands a value back to the main thread 

In Kotlin: viewModelScope.launch { repository.add(...) } 

java 

public void onEquals() { CalculatorUiState current = getCurrentState(); if (current.getExpression().trim().isEmpty() || current.isJustEvaluated()) return; String expression = current.getExpression(); EvaluationResult outcome = evaluator.evaluate(expression); if (outcome instanceof EvaluationResult.Success) { String text = ResultFormatter.format( ((EvaluationResult.Success) outcome).getValue()); update(s -> s.withResult(text).withError(null) .withJustEvaluated(true)); ioExecutor.execute(() -> repository.add(expression, text)); } else { 

CalcError error = ((EvaluationResult.Failure) outcome).getError(); update(s -> s.withResult("").withError(error)); } 

} 

11 

Android Mobile Programming  ·  Session 4 

<!-- End of page 11 -->

---

**L E C T U R E 1** 

## **Who owns background work** 


![](session-04-assets/session-04.pdf-0012-02.png)


AppExecutors is created once and lives as long as the process 

A task keeps running after its screen is gone 

onCleared() does not stop tasks you already submitted 

Never capture a fragment, view or binding in a task Catch expected exceptions inside the task 


![](session-04-assets/session-04.pdf-0012-07.png)


12 

Android Mobile Programming  ·  Session 4 

<!-- End of page 12 -->

---

**L E C T U R E 1** 

## **Blocking calls, LiveData and one-shot results** 


![](session-04-assets/session-04.pdf-0013-02.png)


|**Type**|**Gives you**|**Typical use**|
|---|---|---|
|Blocking method on an executor|One result, later|Insert, delete, one read|
|LiveData<T>from a Room query|Values over time, while observed|Room query, repository|
|MutableLiveDataor<br>MediatorLiveData|Current value, held by the ViewModel|UI state in a ViewModel|
|A status field in the UI state|One-shot result, cleared by the screen|"Saved", "Could not save"|
|DAO writes are plain methods run on a<br>In Kotlin:suspend fun,Flow,State|n executor; reads the UI watches return LiveData<br>FlowandSharedFlowfill these rows||



13 

Android Mobile Programming  ·  Session 4 

<!-- End of page 13 -->

---


![](session-04-assets/session-04.pdf-0014-00.png)



![](session-04-assets/session-04.pdf-0014-01.png)


**A N D R O I D M O B I L E P R O G R A M M I N G** 

**Break: 10 minutes** 

<!-- End of page 14 -->

---

**P A R T 2** 


![](session-04-assets/session-04.pdf-0015-01.png)



![](session-04-assets/session-04.pdf-0015-02.png)


**Local data with Room** Storage options · SharedPreferences · Room entities and DAOs Relations · Migrations · Case study · Individual exercise · Quiz 

**02** 

15 

<!-- End of page 15 -->

---

**L E C T U R E 2** 

## **Storage options compared** 


![](session-04-assets/session-04.pdf-0016-02.png)


|**Option**|**Good for**|**Note**|
|---|---|---|
|SharedPreferences|Small settings|Reads from memory,apply()writes later|
|DataStore|Settings, small typed data|Async, Flow based; easiest from Kotlin|
|Internal files|Private files|getFilesDir(), no permission|
|App-specific external|Large private files|Deleted on uninstall|
|Shared storage|Photos users keep|MediaStore, scoped|
|Room (SQLite)|Structured, queried data|Relations, LiveData|



16 

Android Mobile Programming  ·  Session 4 

<!-- End of page 16 -->

---

**L E C T U R E 2** 

## **SharedPreferences or DataStore** 


![](session-04-assets/session-04.pdf-0017-02.png)


### **SharedPreferences** 

Reads come from memory after one disk load apply() writes later; commit() blocks 

### **Preferences DataStore** 

data is a Kotlin Flow<Preferences> 

edit { } is a suspend, transactional write 

Observe changes with a listener 

Built for Kotlin; awkward to call from Java 

**The course uses SharedPreferences; the Food Review spec requires it** 

17 

Android Mobile Programming  ·  Session 4 

<!-- End of page 17 -->

---

**L E C T U R E 2** 

## **Room step 1: the entity** 

One @Entity class is one table Optional foreign key to folders, with an index 

Time: Instant in Java, INTEGER in SQLite 

@Entity(tableName = "calculations", foreignKeys = @ForeignKey(entity = Folder.class, parentColumns = "id", childColumns = "folderId", onDelete = ForeignKey.SET_NULL), indices = @Index("folderId")) public class Calculation { @PrimaryKey(autoGenerate = true) private final long id; @NonNull private final String expression; @NonNull private final String result; @NonNull private final Instant at; _// INTEGER: epoch millis_ @Nullable private final Long folderId; _// Constructor for Room with all five fields, an @Ignore one_ 


![](session-04-assets/session-04.pdf-0018-05.png)


java 

_// Calculation(id, expression, result, at), getters, equals ..._ 

} 

public class Converters { @TypeConverter public static long toMillis(Instant at) { return at.toEpochMilli(); } @TypeConverter public static Instant toInstant(long ms) { return Instant.ofEpochMilli(ms); } 

} 

18 

Android Mobile Programming  ·  Session 4 

<!-- End of page 18 -->

---

**L E C T U R E 2** 

## **Room step 2: the DAO** 

Reads the UI watches return LiveData 

Other methods block: call them on an executor 

SQL is checked at compile time 


![](session-04-assets/session-04.pdf-0019-05.png)


java 

@Dao 

public interface CalculationDao { @Query("SELECT * FROM calculations ORDER BY at DESC") LiveData<List<Calculation>> observeAll(); @Insert long insert(Calculation calculation); @Query("DELETE FROM calculations") int deleteAll(); @Query("SELECT COUNT(*) FROM calculations") int count(); 

@Query("DELETE FROM calculations WHERE id NOT IN (SELECT id" + " FROM calculations ORDER BY at DESC LIMIT :keep)") int trimTo(int keep); } 

19 

Android Mobile Programming  ·  Session 4 

<!-- End of page 19 -->

---

**L E C T U R E 2** 

## **Room step 3: the database, created once** 


![](session-04-assets/session-04.pdf-0020-02.png)


@Database lists entities and the schema version 

Build it once, in the Application class 

exportSchema writes a JSON file per version 

@Database(entities = {Calculation.class, Folder.class}, version = 1, exportSchema = true) @TypeConverters(Converters.class) public abstract class CalculatorDatabase extends RoomDatabase { public abstract CalculationDao calculationDao(); public abstract FolderDao folderDao(); } public class CalculatorApplication extends Application { private final AppExecutors executors = new AppExecutors(); private HistoryRepository historyRepository; @Override public void onCreate() { super.onCreate(); CalculatorDatabase db = Room.databaseBuilder(this, CalculatorDatabase.class, "calculator.db").build(); historyRepository = new RoomHistoryRepository(db); } _// getExecutors(), getHistoryRepository() ..._ } 

java 

20 

Android Mobile Programming  ·  Session 4 

<!-- End of page 20 -->

---

**L E C T U R E 2** 

## **Relationships in the Calculator** 

One folder groups many calculations 

- A calculation may have no folder: nullable key 

Foreign key on the "many" side, with an index 

Room has no object references between entities 


![](session-04-assets/session-04.pdf-0021-06.png)



![](session-04-assets/session-04.pdf-0021-07.png)


21 

Android Mobile Programming  ·  Session 4 

<!-- End of page 21 -->

---

**L E C T U R E 2** 

## **Querying a relation** 

A plain result class, not an entity @Relation runs a second query for the children 

@Transaction makes both queries consistent 


![](session-04-assets/session-04.pdf-0022-04.png)


java 

public class CalculationWithFolder { @Embedded public Calculation calculation; @Relation(parentColumn = "folderId", entityColumn = "id") @Nullable public Folder folder; } 

public class FolderWithCalculations { @Embedded public Folder folder; @Relation(parentColumn = "id", entityColumn = "folderId") public List<Calculation> calculations; 

} 

_// In FolderDao_ @Transaction @Query("SELECT * FROM folders ORDER BY name") LiveData<List<FolderWithCalculations>> observeWithCalculations(); 

22 

Android Mobile Programming  ·  Session 4 

<!-- End of page 22 -->

---

**L E C T U R E 2** 

## **Schema migrations** 

Changed entity: bump version, then migrate existing data No migration found: Room throws at startup Destructive fallback deletes user data: development only 


![](session-04-assets/session-04.pdf-0023-03.png)


java 

_// Version 2 adds Calculation.note: a nullable String_ static final Migration MIGRATION_1_2 = new Migration(1, 2) { @Override public void migrate(@NonNull SupportSQLiteDatabase db) { db.execSQL("ALTER TABLE calculations ADD COLUMN note TEXT"); } }; Room.databaseBuilder(this, CalculatorDatabase.class, "calculator.db") .addMigrations(MIGRATION_1_2) .build(); _// Alternative when the change is simple and schemas are exported: // @Database(version = 2, ..., //         autoMigrations = {@AutoMigration(from = 1, to = 2)})_ 

23 

Android Mobile Programming  ·  Session 4 

<!-- End of page 23 -->

---

**L E C T U R E 2** 

## **Case study: one "=" press, every layer** 


![](session-04-assets/session-04.pdf-0024-02.png)


The keypad only forwards the tap ExpressionEvaluator computes, with no Android imports 

One transaction: insert, then trim to 50 rows 

The history updates because the LiveData query runs again 


![](session-04-assets/session-04.pdf-0024-06.png)


24 

Android Mobile Programming  ·  Session 4 

<!-- End of page 24 -->

---

**L E C T U R E 2** 

## **Individual exercise: Food Review** 


![](session-04-assets/session-04.pdf-0025-02.png)


#### Food Review, individual, personal project; due on **the date announced on the LMS** 

|**Criterion**|**Points**|
|---|---|
|Submission:.git, APK, README|10|
|Features (scenario checklist)|40|
|Technical: Room, MVVM, Navigation|25|
|User interface: clear, two languages, rotation|15|
|Creative features|10|



LMS: zip with .git, debug APK, README; commits in steps Group final project description: on the LMS after today 

25 

Android Mobile Programming  ·  Session 4 

<!-- End of page 25 -->

---

**L E C T U R E 2** 

## **Concept quiz: five questions** 

Rotate, then process death: where does the expression survive? 

A blocking DAO query runs in onViewCreated. Result? 


![](session-04-assets/session-04.pdf-0026-04.png)


Why observe with getViewLifecycleOwner(), not this? Version raised to 2, no migration added. Result? 

Where do you keep the decimal places setting? 

26 

Android Mobile Programming  ·  Session 4 

<!-- End of page 26 -->

---


![](session-04-assets/session-04.pdf-0027-00.png)



![](session-04-assets/session-04.pdf-0027-01.png)


**P A R T 3** 

# **Calculator demos and Food Review exercise** 

Demo 1: MVVM without a database · Demo 2: Room · Calculator code Exercise: Food Review with Room and MVVM Chat app samples: the technique, not the Food Review code 

**03** 

27 

<!-- End of page 27 -->

---

**E X E R C I S E** 

## **Demo 1: MVVM without a database** 


![](session-04-assets/session-04.pdf-0028-02.png)


Start: Session 3 app, history kept in CalculatorUiState Add HistoryRepository with a fake in-memory implementation CalculatorViewModel exposes LiveData<HistoryUiState> Rotate: same ViewModel, new fragment, no reload Freeze the UI with SystemClock.sleep, then fix it with an executor 


![](session-04-assets/session-04.pdf-0028-04.png)


28 

Android Mobile Programming  ·  Session 4 

<!-- End of page 28 -->

---

**E X E R C I S E** 

## **Calculator code: HistoryRepository and AppExecutors** 


![](session-04-assets/session-04.pdf-0029-02.png)


data/HistoryRepository.ja va: what the ViewModel may ask for @WorkerThread: call add and clear on the executor 

public interface HistoryRepository { @NonNull LiveData<List<Calculation>> observeHistory(); @WorkerThread 

void add(@NonNull String expression, @NonNull String result); @WorkerThread void clear(); 

java 

} 

AppExecutors: one disk thread for the whole app 

public final class AppExecutors { private final ExecutorService diskIO = Executors.newSingleThreadExecutor(); private final Handler mainHandler = new Handler(Looper.getMainLooper()); private final Executor mainThread = mainHandler::post; 

@NonNull public ExecutorService diskIO() { return diskIO; } @NonNull public Executor mainThread() { return mainThread; } } 

29 

Android Mobile Programming  ·  Session 4 

<!-- End of page 29 -->

---

**E X E R C I S E** 

## **Calculator code: the fake repository** 


![](session-04-assets/session-04.pdf-0030-02.png)


Demo 1 only: the history lives in memory 

add runs on the disk thread, so it uses postValue Newest first, at most 50 entries, as in Session 3 

public class FakeHistoryRepository implements HistoryRepository { private static final int MAX_HISTORY = 50; private final MutableLiveData<List<Calculation>> items = new MutableLiveData<>(new ArrayList<>()); private long nextId = 1; @NonNull @Override public LiveData<List<Calculation>> observeHistory() { return items; } @Override public synchronized void add(@NonNull String expression, @NonNull String result) { List<Calculation> next = new ArrayList<>(); next.add(new Calculation(nextId++, expression, result, Instant.now())); next.addAll(items.getValue()); items.postValue(next.size() > MAX_HISTORY ? next.subList(0, MAX_HISTORY) : next); } @Override public void clear() { items.postValue(new ArrayList<>()); } } 

java 

30 

Android Mobile Programming  ·  Session 4 

<!-- End of page 30 -->

---

**E X E R C I S E** 

## **Calculator code: the application and the factory** 


![](session-04-assets/session-04.pdf-0031-02.png)


One CalculatorApplication builds the shared objects 

Register it: android:name=".Calculator Application" 

FACTORY passes them to the ViewModel's constructor 

public class CalculatorApplication extends Application { private final AppExecutors executors = new AppExecutors(); private final HistoryRepository historyRepository = new FakeHistoryRepository(); _// Room in Demo 2_ public AppExecutors getExecutors() { return executors; } public HistoryRepository getHistoryRepository() { return historyRepository; 

} 

} 

_// In CalculatorViewModel. Static imports: APPLICATION_KEY, // createSavedStateHandle_ public static final ViewModelProvider.Factory FACTORY = ViewModelProvider.Factory.from(new ViewModelInitializer<>( CalculatorViewModel.class, extras -> { CalculatorApplication app = 

java 

(CalculatorApplication) extras.get(APPLICATION_KEY); return new CalculatorViewModel( createSavedStateHandle(extras), app.getHistoryRepository(), app.getExecutors().diskIO()); 

})); 

31 

Android Mobile Programming  ·  Session 4 

<!-- End of page 31 -->

---

**E X E R C I S E** 

## **Demo 2: Room behind the same ViewModel** 


![](session-04-assets/session-04.pdf-0032-02.png)


Add the two entities, the DAOs and the database 

Swap in RoomHistoryRepository; UI code unchanged 

Database Inspector: edit a row, the history updates 

Close and reopen the app: the history is still there 

Add note: two crashes, then a working migration 

32 

Android Mobile Programming  ·  Session 4 

<!-- End of page 32 -->

---

**E X E R C I S E** 

## **Calculator code: RoomHistoryRepository** 

Same interface as the fake; the UI does not change 

public class RoomHistoryRepository implements HistoryRepository { public static final int MAX_HISTORY = 50; private final CalculatorDatabase db; private final CalculationDao dao; 

Reads: the DAO's LiveData, passed straight through 

public RoomHistoryRepository(@NonNull CalculatorDatabase db) { this.db = db; this.dao = db.calculationDao(); 

} 

@NonNull @Override public LiveData<List<Calculation>> observeHistory() { return dao.observeAll(); 

Writes: insert and trim in one transaction 

} 


![](session-04-assets/session-04.pdf-0033-10.png)


java 

@WorkerThread @Override public void add(@NonNull String expression, @NonNull String result) { db.runInTransaction(() -> { dao.insert(new Calculation(0, expression, result, Instant.now())); dao.trimTo(MAX_HISTORY); }); } @WorkerThread @Override public void clear() { dao.deleteAll(); } } 

33 

Android Mobile Programming  ·  Session 4 

<!-- End of page 33 -->

---

**E X E R C I S E** 

## **The task** 

Restaurant entity and a Room database 

A repository that runs writes on a background executor 

A simple form that inserts a new restaurant 


![](session-04-assets/session-04.pdf-0034-05.png)


DAO: an insert method and a query returning LiveData 

A ViewModel exposing LiveData to the list 

The list updates by itself and survives rotation 

34 

Android Mobile Programming  ·  Session 4 

<!-- End of page 34 -->

---

**E X E R C I S E** 

## **Starter project** 

**Start from** 

Your Session 3 Food Review project, or the LMS starter 


![](session-04-assets/session-04.pdf-0035-04.png)


### **After class** 

Reference solution on the LMS after class 

Hard-coded restaurants, list, detail, Call button Catalog lists Room and Lifecycle 

**Sync Gradle first: Room's first build is slow** 

35 

Android Mobile Programming  ·  Session 4 

<!-- End of page 35 -->

---

**E X E R C I S E** 

## **Acceptance checklist** 

Restaurant is an @Entity; the DAO has an insert and a LiveData query 

ViewModel exposes read-only LiveData, observed with getViewLifecycleOwner() 


![](session-04-assets/session-04.pdf-0036-04.png)


No fragment or activity touches the DAO or database 

Saving the form adds a row; the list updates by itself 

Rotation keeps the list and the typed form text 

36 

Android Mobile Programming  ·  Session 4 

<!-- End of page 36 -->

---

**E X E R C I S E** 

## **Chat app sample: an entity and a DAO with LiveData** 


![](session-04-assets/session-04.pdf-0037-02.png)


Technique only, shown with Chat app contacts 

The UI's read returns LiveData; insert blocks 

@Entity(tableName = "contacts") public class Contact { @PrimaryKey(autoGenerate = true) public long id; @NonNull public String name = ""; @NonNull public String username = ""; 

} 

java 

The repository sends every write to the executor 

@Dao public interface ContactDao { 

@Insert long insert(Contact contact); 

@Query("SELECT * FROM contacts ORDER BY name COLLATE NOCASE") LiveData<List<Contact>> observeAll(); } 

_// ContactRepository_ 

LiveData<List<Contact>> observeAll() { return dao.observeAll(); } void add(Contact c) { ioExecutor.execute(() -> dao.insert(c)); } 

37 

Android Mobile Programming  ·  Session 4 

<!-- End of page 37 -->

---

**E X E R C I S E** 

## **Chat app sample: insert from a form through the ViewModel** 


![](session-04-assets/session-04.pdf-0038-02.png)


The ViewModel validates, then calls the repository 

The fragment observes with getViewLifecycleOwner() The form never touches the list: LiveData updates it 

_// ContactsViewModel; getContacts() returns repo.observeAll()_ public boolean addContact(String name, String username) { String n = name.trim(), u = username.trim(); if (n.isEmpty() || u.isEmpty()) return false; Contact contact = new Contact(); contact.name = n; contact.username = u; repository.add(contact); _// runs on the executor_ return true; 

} 

java 

_// ContactsFragment.onViewCreated_ viewModel.getContacts().observe(getViewLifecycleOwner(), adapter::submitList); binding.saveButton.setOnClickListener(v -> { boolean ok = viewModel.addContact(text(binding.nameInput), text(binding.usernameInput)); 

if (!ok) binding.nameInput.setError(getString(R.string.required)); 

}); 

38 

Android Mobile Programming  ·  Session 4 

<!-- End of page 38 -->

---

**E X E R C I S E** 

## **Stretch task and work time** 

Stretch: a Dish entity related to Restaurant 

Detail reads one restaurant by id as LiveData 


![](session-04-assets/session-04.pdf-0039-04.png)


Show a restaurant's dishes on the detail screen 

Check tables in the Database Inspector 

Stuck for 5 minutes? Raise your hand 

39 

Android Mobile Programming  ·  Session 4 

<!-- End of page 39 -->

---

**E X E R C I S E** 

## **Code review checklist** 

Layering: does any fragment import the DAO? 

Observation: getViewLifecycleOwner(), not this? 

Schema: version, exportSchema and the schema file committed? 


![](session-04-assets/session-04.pdf-0040-05.png)


Threading: any blocking DAO call on the main thread? 

State: one UI state class, exposed read-only? 

Strings and names: no hard-coded text, clear class names 

40 

Android Mobile Programming  ·  Session 4 

<!-- End of page 40 -->

---

**E X E R C I S E** 

## **Summary and before Session 5** 

### **Today** 

UI and data layers, one source of truth ViewModel with LiveData, observed per view lifecycle 

Executors keep the main thread free Room: entities, DAOs, LiveData, relations, migrations 


![](session-04-assets/session-04.pdf-0041-05.png)


### **Before Session 5** 

Finish the core task and push it 

Food Review: guide milestones 1 to 3 Read "Connect to the network" and "Offline-first app" 

Food Review: due date on the LMS 

41 

Android Mobile Programming  ·  Session 4 

<!-- End of page 41 -->

---

