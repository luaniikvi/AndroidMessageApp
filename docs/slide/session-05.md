
![](session-05-assets/session-05.pdf-0001-00.png)



![](session-05-assets/session-05.pdf-0001-01.png)


**A N D R O I D M O B I L E P R O G R A M M I N G** 

**Session 5: Networking, real-time messaging and background work** 

Bang Nguyen · Senior Solution Architect · FPT Software 

<!-- End of page 1 -->

---

**R E V I E W** 


![](session-05-assets/session-05.pdf-0002-01.png)



![](session-05-assets/session-05.pdf-0002-02.png)


# **Review** 

Session 4 recap 

2 

<!-- End of page 2 -->

---

**R E V I E W** 

## **Session 4 recap: the layers we build on** 

UI layer: fragments observe LiveData from a ViewModel 

HistoryRepository hides where the data comes from 

Executors keep slow work off the main thread 


![](session-05-assets/session-05.pdf-0003-05.png)


CalculatorViewModel survives rotation and runs work on an executor 

Room: Calculation, CalculationDao and queries that return LiveData 

Single source of truth: one owner per piece of data 

3 

Android Mobile Programming  ·  Session 5 

<!-- End of page 3 -->

---

**P A R T 1** 


![](session-05-assets/session-05.pdf-0004-01.png)



![](session-05-assets/session-05.pdf-0004-02.png)


**Networking and REST clients** Mobile constraints · Permissions and cleartext · Retrofit and OkHttp JSON with Gson · Interceptors and timeouts · Errors 

**01** 

4 

<!-- End of page 4 -->

---

**L E C T U R E 1** 

## **Why networking on a phone is different** 


![](session-05-assets/session-05.pdf-0005-02.png)


Latency: hundreds of milliseconds per request on mobile data 

Connectivity comes and goes: lifts, trains, airplane mode 

Metered networks: users pay for every megabyte 

Battery: the radio is one of the biggest drains 

Main thread: network calls on it crash the app 

Untrusted networks: public Wi-Fi can read cleartext traffic 

5 

Android Mobile Programming  ·  Session 5 

<!-- End of page 5 -->

---

**L E C T U R E 1** 

## **INTERNET permission and connectivity** 


![](session-05-assets/session-05.pdf-0006-02.png)


INTERNET: install-time permission, no prompt for the user 

ACCESS_NETWORK_STATE to read connectivity 

Online is a hint: every call can still fail 

java 

_// AndroidManifest.xml declares:_ 

_//   android.permission.INTERNET //   android.permission.ACCESS_NETWORK_STATE_ public static boolean isOnline(Context context) { ConnectivityManager cm = 

context.getSystemService(ConnectivityManager.class); NetworkCapabilities caps = 

cm.getNetworkCapabilities(cm.getActiveNetwork()); if (caps == null) return false; return caps.hasCapability(NET_CAPABILITY_INTERNET) && caps.hasCapability(NET_CAPABILITY_VALIDATED); } 

public static boolean isMetered(Context context) { return context.getSystemService(ConnectivityManager.class) .isActiveNetworkMetered(); } 

6 

Android Mobile Programming  ·  Session 5 

<!-- End of page 6 -->

---

**L E C T U R E 1** 

## **Cleartext traffic and network security config** 


![](session-05-assets/session-05.pdf-0007-02.png)


Cleartext HTTP is blocked by default when targeting API 28+ Allow it only for the development hosts 

Better: keep this file in the debug source set 

_<!-- res/xml/network_security_config.xml (reference) -->_ <network-security-config> <base-config cleartextTrafficPermitted="false" /> <domain-config cleartextTrafficPermitted="true"> <domain includeSubdomains="false">10.0.2.2</domain> <domain includeSubdomains="false">localhost</domain> <domain includeSubdomains="false">127.0.0.1</domain> </domain-config> </network-security-config> 

xml 

_<!-- AndroidManifest.xml -->_ <application android:name=".ChatApp" android:networkSecurityConfig="@xml/network_security_config" ... > 

7 

Android Mobile Programming  ·  Session 5 

<!-- End of page 7 -->

---

**L E C T U R E 1** 

## **Retrofit, OkHttp and a converter** 


![](session-05-assets/session-05.pdf-0008-02.png)


Retrofit turns an annotated interface into HTTP calls OkHttp does the actual work: connections, TLS, caching 

Interceptors see every request and response 

A converter maps JSON to plain Java classes 


![](session-05-assets/session-05.pdf-0008-06.png)


8 

Android Mobile Programming  ·  Session 5 

<!-- End of page 8 -->

---

**L E C T U R E 1** 

## **The ChatApi interface** 

Three of its endpoints: login, history, send Each method returns a Call<T>; nothing is sent until it runs Relative paths: no leading slash after a base URL In Kotlin: suspend fun login(@Body body: LoginRequest): AuthResponse 


![](session-05-assets/session-05.pdf-0009-03.png)


java 

public interface ChatApi { int PAGE_SIZE = 50; @POST("api/auth/login") Call<AuthResponse> login(@Body LoginRequest body); @GET("api/conversations/{id}/messages") Call<List<MessageDto>> messages( @Path("id") String conversationId, @Query("before") Long before, _// null: left out_ @Query("limit") int limit); @POST("api/conversations/{id}/messages") Call<MessageDto> sendMessage( @Path("id") String conversationId, @Body SendMessageRequest body); _// ... register, conversations(), uploadMedia() and more_ } 

9 

Android Mobile Programming  ·  Session 5 

<!-- End of page 9 -->

---

**L E C T U R E 1** 

## **JSON to Java with Gson** 

Gson matches JSON keys to field names by reflection DTOs mirror the JSON, not the Room entity A missing key becomes null or 0 unless the field is @Required 


![](session-05-assets/session-05.pdf-0010-03.png)


java 

_// data/remote/dto/MessageDto.java: field names are the JSON keys_ public final class MessageDto { @Required private String id; @Required private String clientId; @Required private String conversationId; @Required private String senderId; @Required private String type; _// TEXT, IMAGE, AUDIO, LOCATION_ private String text; _// null when unused_ private String mediaUrl; _// ... durationMs, latitude, longitude_ @Required private long createdAt; _// epoch milliseconds_ 

private MessageDto() { } _// for Gson // ... constructor and getters_ } 

10 

Android Mobile Programming  ·  Session 5 

<!-- End of page 10 -->

---

**L E C T U R E 1** 

## **Building Retrofit and OkHttp once** 


![](session-05-assets/session-05.pdf-0011-02.png)


One OkHttpClient per app, shared with the WebSocket Timeouts and logging set on the client 

Base URL from BuildConfig, so builds can differ 

_// AppContainer constructor: runs once, from ChatApp.onCreate()_ HttpLoggingInterceptor logging = new HttpLoggingInterceptor(); logging.setLevel(BuildConfig.DEBUG ? HttpLoggingInterceptor.Level.BASIC : HttpLoggingInterceptor.Level.NONE); okHttpClient = new OkHttpClient.Builder() .addInterceptor(new AuthInterceptor(tokenStore, sessionEvents)) .addInterceptor(logging) .connectTimeout(15, TimeUnit.SECONDS) .readTimeout(30, TimeUnit.SECONDS) .writeTimeout(60, TimeUnit.SECONDS) _// photo and voice uploads_ .build(); 

java 

api = new Retrofit.Builder() .baseUrl(BuildConfig.BASE_URL) _// http://10.0.2.2:8080/_ .client(okHttpClient) .addConverterFactory(GsonConverterFactory.create(NetworkJson.GSON)) .build() .create(ChatApi.class); 

11 

Android Mobile Programming  ·  Session 5 

<!-- End of page 11 -->

---

**L E C T U R E 1** 

## **Interceptors and timeouts** 

### **Application interceptors** 

Added with addInterceptor 

Run once per call, even with redirects Chat app: AuthInterceptor adds Authorization: Bearer 


![](session-05-assets/session-05.pdf-0012-05.png)


### **Network interceptors** 

Added with addNetworkInterceptor Run for each real network request See redirects and final wire headers 

**Timeouts: connect, read, write default to 10 s; call has none** 

12 

Android Mobile Programming  ·  Session 5 

<!-- End of page 12 -->

---

**L E C T U R E 1** 

## **Turning failures into results** 

Every failure becomes a value the UI can show 

HTTP errors become ApiException with the status 

Repositories return ApiResult; they do not throw 


![](session-05-assets/session-05.pdf-0013-05.png)


java 

_// ApiCall.run: blocking work in, a value or the error out_ public static <T> ApiResult<T> run(Block<T> block) { try { 

return ApiResult.success(block.run()); } catch (HttpException e) { 

return ApiResult.failure(toApiException(e)); _// status + code_ } catch (Exception e) { 

return ApiResult.failure(e); _// IOException passes through_ } 

} 

_// ErrorMessages.toMessageRes(error)_ 

if (error instanceof ApiException) { switch (((ApiException) error).getStatus()) { _// ... 400, 401, 403, 404, 409: one message each_ default: return R.string.error_server; 

} 

} 

if (error instanceof IOException) return R.string.error_network; return R.string.error_generic; 

13 

Android Mobile Programming  ·  Session 5 

<!-- End of page 13 -->

---


![](session-05-assets/session-05.pdf-0014-00.png)



![](session-05-assets/session-05.pdf-0014-01.png)


**A N D R O I D M O B I L E P R O G R A M M I N G** 

**Break: 10 minutes** 

<!-- End of page 14 -->

---

**02** 


![](session-05-assets/session-05.pdf-0015-01.png)



![](session-05-assets/session-05.pdf-0015-02.png)


**P A R T 2** 

**Offline first, real time and background work** 

Room as the source of truth · Sync and UI states · WebSockets Services and receivers · WorkManager · Notifications 

15 

<!-- End of page 15 -->

---

**L E C T U R E 2** 

## **Offline first: Room is the source of truth** 


![](session-05-assets/session-05.pdf-0016-02.png)


The UI observes Room, never the network The network only refreshes the cache Offline: users see the last good data One place to merge, deduplicate and sort 


![](session-05-assets/session-05.pdf-0016-04.png)


16 

Android Mobile Programming  ·  Session 5 

<!-- End of page 16 -->

---

**L E C T U R E 2** 

## **The offline-first repository** 

Reading never touches the network refreshLatest() writes to Room; the LiveData does the rest 

Paging: before is the oldest server time we hold 


![](session-05-assets/session-05.pdf-0017-04.png)


java 

_// MessageRepositoryImpl; conversationId shortened to id,_ 

_// PAGE_SIZE statically imported from ChatApi_ public LiveData<List<Message>> observeMessages(String id) { 

return Transformations.map(messageDao.observeMessages(id), rows -> { /* ... Mappers.toDomain(row) for each row */ }); 

} 

public ApiResult<Void> refreshLatest(String id) { _// @WorkerThread_ return ApiCall.run(() -> { 

for (MessageDto dto : ApiCall.execute(api.messages(id, null, PAGE_SIZE))) messageDao.upsertByClientId(Mappers.toEntity(dto)); 

return null; 

- }); 

} 

public ApiResult<Boolean> loadOlder(String id) { _// @WorkerThread_ return ApiCall.run(() -> { 

Long before = messageDao.oldestServerTime(id); 

List<MessageDto> page = ApiCall.execute(api.messages(id, before, PAGE_SIZE)); for (MessageDto dto : page) messageDao.upsertByClientId(Mappers.toEntity(dto)); return page.size() >= PAGE_SIZE; _// more pages may exist_ 

   - }); 

- } 

17 

Android Mobile Programming  ·  Session 5 

<!-- End of page 17 -->

---

**L E C T U R E 2** 

## **Synchronisation strategies** 


![](session-05-assets/session-05.pdf-0018-02.png)


|**Strategy**|**When it runs**|**Good for**|
|---|---|---|
|Refresh on open|Screen starts|Lists that change daily|
|Pull to refresh|User asks|Giving users control|
|Periodic sync|WorkManager, 15 min or more|Data ready before opening|
|Server push|WebSocket or push message|Chat, live counters|
|Outbox queue|When the network returns|Writes made offline|



#### Decide per table who wins a conflict: server or device 

18 

Android Mobile Programming  ·  Session 5 

<!-- End of page 18 -->

---

**L E C T U R E 2** 

## **Loading and error states over a cache** 


![](session-05-assets/session-05.pdf-0019-02.png)


One UiState exposed as LiveData 

No cache and a failure: full-screen error with Retry Cache and a failure: keep the list, show a Snackbar 

Refreshing: small indicator, never hide the list 


![](session-05-assets/session-05.pdf-0019-06.png)


19 

Android Mobile Programming  ·  Session 5 

<!-- End of page 19 -->

---

**L E C T U R E 2** 

## **Real time: sockets and WebSockets** 


![](session-05-assets/session-05.pdf-0020-02.png)


Polling: simple, but slow and drains the battery TCP socket: a raw byte stream, you design framing WebSocket: HTTP upgrade, then message frames both ways Works through proxies and TLS like HTTP (wss://) 


![](session-05-assets/session-05.pdf-0020-04.png)


20 

Android Mobile Programming  ·  Session 5 

<!-- End of page 20 -->

---

**L E C T U R E 2** 

## **A WebSocket client with OkHttp** 


![](session-05-assets/session-05.pdf-0021-02.png)


Same OkHttpClient: same interceptors and connection pool 

socketUrl = Strings.trimEnd(baseUrl, '/') .replaceFirst("http", "ws") + "/ws"; 

java 

Callbacks run on an OkHttp thread, not main 

Events go to listeners, then into Room on one thread 

private void open() { _// called while holding the lock_ String token = tokenProvider.get(); if (token == null) return; 

String url = socketUrl + "?token=" + URLEncoder.encode(token, "UTF-8"); _// try/catch elided_ socket = okHttpClient.newWebSocket( new Request.Builder().url(url).build(), new Listener()); 

} 

In Kotlin: events as a SharedFlow, connected as a StateFlow 

private final class Listener extends WebSocketListener { @Override public void onMessage(WebSocket webSocket, String text) { if (!isCurrent(webSocket)) return; RealtimeEvent event = RealtimeEvent.parse(gson, text); if (event != null) emit(event); _// to every EventListener_ } _// onOpen: attempt = 0, schedule the ping, emit Connected // onClosed, onFailure: 4401 or 401 -> stop; else reconnect_ } 

21 

Android Mobile Programming  ·  Session 5 

<!-- End of page 21 -->

---

**L E C T U R E 2** 

## **Chat payloads and reconnecting** 

Text: one JSON object per frame, with a type field 

Exponential backoff with a cap: 1, 2, 4 seconds, up to 30 

Give each message a client-made ID to drop duplicates 


![](session-05-assets/session-05.pdf-0022-05.png)


Images and audio: upload over HTTP, then send a URL 

After reconnecting, fetch what you missed over REST 

Stop reconnecting when the server rejects your token 

22 

Android Mobile Programming  ·  Session 5 

<!-- End of page 22 -->

---

**L E C T U R E 2** 

## **Background work: what Android allows** 


![](session-05-assets/session-05.pdf-0023-02.png)


|**Tool**|**Use it for**|**Limits since API 26**|
|---|---|---|
|Foreground service|Work the user notices now|Visible notification; type needed on API 34+|
|Background service|Short work while app is visible|Stopped soon after the app leaves|
|BroadcastReceiver|Reacting to system events|Few implicit broadcasts reach manifest receivers|
|WorkManager|Deferrable, guaranteed work|Runs when constraints allow; not exact|



Default choice for "must happen eventually": WorkManager 

23 

Android Mobile Programming  ·  Session 5 

<!-- End of page 23 -->

---

**L E C T U R E 2** 

## **A Worker for the outbox** 

doWork() runs on a WorkManager background thread Input data: just the clientId, never the message Return success, retry or failure 

In Kotlin: CoroutineWorker with suspend fun doWork() 

public class SendMessageWorker extends Worker { public static final String KEY_CLIENT_ID = "clientId"; public static final int MAX_ATTEMPTS = 3; _// ... constructor (Context, WorkerParameters) calls super_ @NonNull @Override public Result doWork() { String clientId = getInputData().getString(KEY_CLIENT_ID); if (clientId == null) return Result.success(); MessageRepository repository = ((ChatApp) getApplicationContext()) .getContainer().getMessageRepository(); switch (repository.deliver(clientId)) { case SENT: case FAILED: return Result.success(); case RETRY: default: if (getRunAttemptCount() + 1 >= MAX_ATTEMPTS) { repository.markFailed(clientId); return Result.success(); } return Result.retry(); } } } 


![](session-05-assets/session-05.pdf-0024-05.png)


java 

24 

Android Mobile Programming  ·  Session 5 

<!-- End of page 24 -->

---

**L E C T U R E 2** 

## **Scheduling with constraints and retries** 


![](session-05-assets/session-05.pdf-0025-02.png)


Unique work: one named chain keeps messages in order 

Constraints: network type, charging, battery not low Periodic work: 15 minutes minimum interval 

_// WorkManagerSendScheduler.enqueue(clientId)_ OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(SendMessageWorker.class) .setInputData(new Data.Builder() .putString(SendMessageWorker.KEY_CLIENT_ID, clientId).build()) .setConstraints(new Constraints.Builder() .setRequiredNetworkType(NetworkType.CONNECTED).build()) .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS) .build(); 

workManager.enqueueUniqueWork(QUEUE_NAME, _// "send-messages"_ ExistingWorkPolicy.APPEND_OR_REPLACE, request); _// SyncWorker.schedule(workManager)_ PeriodicWorkRequest sync = new PeriodicWorkRequest.Builder( SyncWorker.class, 15, TimeUnit.MINUTES) .setConstraints(new Constraints.Builder() .setRequiredNetworkType(NetworkType.CONNECTED).build()) .build(); workManager.enqueueUniquePeriodicWork( UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, sync); _// "periodic-sync"_ 

java 

25 

Android Mobile Programming  ·  Session 5 

<!-- End of page 25 -->

---

**L E C T U R E 2** 

## **Notifications and POST_NOTIFICATIONS** 


![](session-05-assets/session-05.pdf-0026-02.png)


Every notification belongs to a channel (API 26+) API 33+: declare and request POST_NOTIFICATIONS Denied: the app still works, just silently 

_// MessageNotifier.createChannel(), once from AppContainer.start()_ NotificationChannel channel = new NotificationChannel( CHANNEL_ID, _// "messages"_ context.getString(R.string.notification_channel_messages), NotificationManager.IMPORTANCE_HIGH); context.getSystemService(NotificationManager.class) .createNotificationChannel(channel); 

_// showConversation(): skip silently without the permission_ if (!canNotify()) return; _// POST_NOTIFICATIONS on API 33+_ Notification notification = new NotificationCompat.Builder(context, CHANNEL_ID) .setSmallIcon(R.drawable.ic_notification) .setContentTitle(conversation.displayTitle(currentUserId)) .setContentText(body) .setAutoCancel(true) .setContentIntent(pendingIntent) _// NavDeepLinkBuilder_ .build(); NotificationManagerCompat.from(context) .notify(notificationId(conversation.getId()), notification); 

java 

26 

Android Mobile Programming  ·  Session 5 

<!-- End of page 26 -->

---

**L E C T U R E 2** 

## **Quiz: five questions** 

1. Why does http://10.0.2.2 fail with a CLEARTEXT error? 

3. The socket dropped for two minutes. What must the client do? 


![](session-05-assets/session-05.pdf-0027-04.png)


   2. Where should the chat screen read its messages from? 

   4. What does WorkManager do with a 5- minute periodic request? 

5. On Android 13, message notifications never appear. What is missing? 

27 

Android Mobile Programming  ·  Session 5 

<!-- End of page 27 -->

---


![](session-05-assets/session-05.pdf-0028-00.png)



![](session-05-assets/session-05.pdf-0028-01.png)


**P A R T 3** 

# **Chat client demos and exercise** 

Demos: REST login · Offline first · WebSocket · Outbox and notifications Exercise: Food Review reminders, with two Chat app samples 

**03** 

28 

<!-- End of page 28 -->

---

**E X E R C I S E** 

## **Demo 1: login and the conversation list** 

Seed and start the reference server on port 8080 

Remove the cleartext rule: login fails with CLEARTEXT 

Restore the network security config and rerun 

- Wrong password: the 401 becomes a message on screen 

Log in as An and watch Logcat (OkHttp tag) 

Stop the server and pull to refresh: a 


![](session-05-assets/session-05.pdf-0029-08.png)



![](session-05-assets/session-05.pdf-0029-09.png)


network error 

29 

Android Mobile Programming  ·  Session 5 

<!-- End of page 29 -->

---

**E X E R C I S E** 

## **Demo 2: offline first with airplane mode** 


![](session-05-assets/session-05.pdf-0030-02.png)


Airplane mode on, kill the app, open it again 

The list and the chat history come from Room 

Pull to refresh: a Snackbar, and the list stays 

Back online: Bình's new message arrives 

Database Inspector: the messages table 

Paging with before: two older messages 

30 

Android Mobile Programming  ·  Session 5 

<!-- End of page 30 -->

---

**E X E R C I S E** 

## **Demo 3: new messages over the WebSocket** 


![](session-05-assets/session-05.pdf-0031-02.png)


Bình sends a message: it appears within a second 

The same clientId again: 200, and nothing new appears 

Stop the server: reconnects after 1, 2, 4, 8 seconds 

Start it again: resync() catches up over REST 

One more message: live delivery is back 

31 

Android Mobile Programming  ·  Session 5 

<!-- End of page 31 -->

---

**E X E R C I S E** 

## **Demo 4: the outbox and a message notification** 


![](session-05-assets/session-05.pdf-0032-02.png)


Fresh install: Allow the notification permission Background Task Inspector: the sendmessages chain 

Airplane mode, send: the bubble waits as sending 

Back online: the worker sends it, still one row 

App in the background: a heads-up notification 

Don't allow: no notification and no crash 

32 

Android Mobile Programming  ·  Session 5 

<!-- End of page 32 -->

---

**E X E R C I S E** 

## **Task and starter project** 


![](session-05-assets/session-05.pdf-0033-02.png)


### **Core task** 

A Worker picks one restaurant from Room Notification on the app's own reminder channel 

Unique periodic work, once a day Tap opens that restaurant's detail screen 

### **Starter project** 

Your Session 4 Food Review, or the LMS starter 

WorkManager already in the version catalog Bundled JSON seed and Room database included No server: all data stays on the device 

**Ask for POST_NOTIFICATIONS on Android 13+ and handle denial** 

33 

Android Mobile Programming  ·  Session 5 

<!-- End of page 33 -->

---

**E X E R C I S E** 

## **Acceptance checklist** 

Background Task Inspector shows one periodic request 

The notification names a real restaurant, favourites first 

Tapping it opens that restaurant's detail screen 


![](session-05-assets/session-05.pdf-0034-05.png)


Reopening the app never adds a second one 

Permission denied: no crash, a message says reminders are off 

No network permission and no network call in Food Review 

34 

Android Mobile Programming  ·  Session 5 

<!-- End of page 34 -->

---

**E X E R C I S E** 

## **Chat app sample: a Worker that posts a notification** 


![](session-05-assets/session-05.pdf-0035-02.png)


Technique only, shown with a daily Chat app unread digest doWork() is off the main thread: a blocking DAO call is fine The tap opens one chat: its ID goes into an immutable intent 

java 

_// UnreadDigestWorker extends Worker; constructor calls super_ @NonNull @Override public Result doWork() { Context ctx = getApplicationContext(); Conversation c = ChatDb.get(ctx).conversationDao() .findMostUnread(); _// blocking query: fine here_ if (c == null || !Digest.canNotify(ctx)) return Result.success(); Intent open = new Intent(ctx, MainActivity.class) .putExtra(MainActivity.EXTRA_CONVERSATION_ID, c.getId()); PendingIntent tap = PendingIntent.getActivity(ctx, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT); var n = new NotificationCompat.Builder(ctx, Digest.CHANNEL_ID) .setSmallIcon(R.drawable.ic_notification) .setContentTitle(c.getTitle()) .setContentText(ctx.getString(R.string.digest_text)) .setContentIntent(tap).setAutoCancel(true).build(); NotificationManagerCompat.from(ctx).notify(Digest.NOTIFY_ID, n); return Result.success(); 

} 

35 

Android Mobile Programming  ·  Session 5 

<!-- End of page 35 -->

---

**E X E R C I S E** 

## **Chat app sample: schedule it once a day and ask for permission** 


![](session-05-assets/session-05.pdf-0036-02.png)


Create the channel at app start, before any notify 

Unique periodic work with KEEP: one request, however many starts API 33+: ask for POST_NOTIFICATIONS; denied means no crash 

java 

_// ChatApp.onCreate(): the channel first, then the schedule_ NotificationChannel ch = new NotificationChannel(Digest.CHANNEL_ID, getString(R.string.digest_channel), NotificationManager.IMPORTANCE_DEFAULT); getSystemService(NotificationManager.class) .createNotificationChannel(ch); PeriodicWorkRequest daily = new PeriodicWorkRequest.Builder( UnreadDigestWorker.class, 1, TimeUnit.DAYS).build(); WorkManager.getInstance(this).enqueueUniquePeriodicWork( "unread-digest", ExistingPeriodicWorkPolicy.KEEP, daily); 

_// ConversationsFragment: register as a field, launch on API 33+_ ActivityResultLauncher<String> ask = registerForActivityResult( new ActivityResultContracts.RequestPermission(), granted -> { if (!granted) showDigestOff(); _// the app keeps working_ }); if (Build.VERSION.SDK_INT >= 33) { ask.launch(Manifest.permission.POST_NOTIFICATIONS); } 

36 

Android Mobile Programming  ·  Session 5 

<!-- End of page 36 -->

---

**E X E R C I S E** 

## **Stretch task and hands-on time** 

Stretch: a reminder switch on the settings screen 

On: enqueue the unique work; off: cancel it 


![](session-05-assets/session-05.pdf-0037-04.png)


Store the choice in SharedPreferences 

Work time: 30 minutes, until 2:35 

Unfinished core task: finish at home before Session 6 

37 

Android Mobile Programming  ·  Session 5 

<!-- End of page 37 -->

---

**E X E R C I S E** 

## **Code review checklist** 

One unique work name, enqueued with KEEP 

Permission requested on API 33+; denial handled 

Worker reads Room with a blocking call in doWork() 


![](session-05-assets/session-05.pdf-0038-05.png)


Channel created once, at app start 

PendingIntent built with FLAG_IMMUTABLE 

Notification text from strings.xml, never hard-coded 

38 

Android Mobile Programming  ·  Session 5 

<!-- End of page 38 -->

---


![](session-05-assets/session-05.pdf-0039-00.png)



![](session-05-assets/session-05.pdf-0039-01.png)


**F I N A L P R O J E C T K I C K O F F** 

# **Final project kickoff: the Chat app** 

A chat app with its own back end, built by a team Text, photo and voice messages in real time, offline queue 

39 

<!-- End of page 39 -->

---

**F I N A L P R O J E C T K I C K O F F** 

## **Teams: register yours before you leave** 

3 to 5 members; about 18 teams of 4 

No team at the end of class? The instructor places you 

One shared repository; changes through reviewed pull requests 


![](session-05-assets/session-05.pdf-0040-05.png)


Register your team before you leave today Every member writes a real share of the Android client 

All development happens outside class 

40 

Android Mobile Programming  ·  Session 5 

<!-- End of page 40 -->

---

**F I N A L P R O J E C T K I C K O F F** 

## **Deliverables and deadline** 


![](session-05-assets/session-05.pdf-0041-02.png)


Due on the date announced on the LMS 

|**Deliverable**|**Detail**|
|---|---|
|Source code|Zip of app and back end, with.git|
|Report|Word document (.docx)|
|Screenshots|One per feature|
|APK|Installable build of the app|



No late submissions without an approved reason 

41 

Android Mobile Programming  ·  Session 5 

<!-- End of page 41 -->

---

**F I N A L P R O J E C T K I C K O F F** 

## **Rubric and presentation format** 


![](session-05-assets/session-05.pdf-0042-02.png)


|**Criterion**|**Pts**|**Criterion**|**Pts**|
|---|---|---|---|
|Submission|5|Creative features|5|
|Core features|20|Quality: UI, unit tests|15|
|Advanced features|15|Presentation, demo, Q&A|40|



Member score: total × contribution factor, 0.9 to 1.1 Session 8: 10 minutes per team, 6 talk and demo, 4 Q&A 

Demo: two devices exchanging messages on the projector 

42 

Android Mobile Programming  ·  Session 5 

<!-- End of page 42 -->

---

**F I N A L P R O J E C T K I C K O F F** 

## **Summary and before Session 6** 

Retrofit over OkHttp; Room is the source of truth 

WorkManager for guaranteed work; notifications need a channel 

Register your Chat app team before you leave 


![](session-05-assets/session-05.pdf-0043-05.png)


WebSockets for push; reconnect, catch up, deduplicate 

Submit Food Review by the LMS deadline 

Next: Session 6, device capabilities and security 

43 

Android Mobile Programming  ·  Session 5 

<!-- End of page 43 -->

---

