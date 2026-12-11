
![](session-06-assets/session-06.pdf-0001-00.png)



![](session-06-assets/session-06.pdf-0001-01.png)


**A N D R O I D M O B I L E P R O G R A M M I N G** 

**Session 6: Device capabilities and security** Bang Nguyen · Senior Solution Architect · FPT Software 

<!-- End of page 1 -->

---

**R E V I E W** 

# **Session 5 recap: the app talks to a server** 


![](session-06-assets/session-06.pdf-0002-02.png)


Retrofit Call objects run GET /api/conversations 

Room is the single source of truth 

UI shows loading, content and error states 

The WebSocket pushes new messages to the client 

SendMessageWorker sends the outbox with WorkManager 

POST_NOTIFICATIONS is a runtime permission on API 33+ 

2 

Android Mobile Programming  ·  Session 6 

<!-- End of page 2 -->

---

**R E V I E W** 

# **Today: from the network to the device** 


![](session-06-assets/session-06.pdf-0003-02.png)


|**Time**|**Segment**|**Content**|
|---|---|---|
|0:10 to 0:49|Lecture 1|Permissions, location, maps, media|
|0:59 to 1:42|Lecture 2|Intents, security, OWASP, quiz|
|1:42 to 3:00|Part 3|Three demos, two Chat app samples, then Food Review maps|



Individual exercise has closed; no late submissions 

3 

Android Mobile Programming  ·  Session 6 

<!-- End of page 3 -->

---

**P A R T 1** 


![](session-06-assets/session-06.pdf-0004-01.png)



![](session-06-assets/session-06.pdf-0004-02.png)


**Permissions, location and media** Permission model · Fused location · Geocoding · Maps SDK Camera and photo picker · Audio and video · Canvas 

**01** 

4 

<!-- End of page 4 -->

---

**L E C T U R E 1** 

# **Install-time and runtime permissions** 


![](session-06-assets/session-06.pdf-0005-02.png)


**Install-time (normal, signature)** 

Granted when the app is installed INTERNET, ACCESS_NETWORK_STATE, VIBRATE 

User cannot revoke them one by one 

**Runtime (dangerous)** 

User grants while the app runs 

Location, CAMERA, RECORD_AUDIO POST_NOTIFICATIONS, READ_MEDIA_IMAGES on API 33+ Revocable in Settings at any time 

**Declare every permission in the manifest; request dangerous ones in context** 

5 

Android Mobile Programming  ·  Session 6 

<!-- End of page 5 -->

---

**L E C T U R E 1** 

# **The runtime permission flow** 


![](session-06-assets/session-06.pdf-0006-02.png)


Check first, every time Explain in your own UI when the system suggests it Denied twice: the dialog no longer appears Keep the feature usable without the permission 


![](session-06-assets/session-06.pdf-0006-04.png)


6 

Android Mobile Programming  ·  Session 6 

<!-- End of page 6 -->

---

**L E C T U R E 1** 

# **PermissionRequester: the flow written once** 


![](session-06-assets/session-06.pdf-0007-02.png)


One class runs the flow for every runtime permission Created as a field, so it registers before onStart Fine and coarse together; any grant is enough 

public PermissionRequester(Fragment fragment, String[] permissions, int rationale, int deniedMessage, Runnable onGranted) { _// ... store the arguments in final fields_ this.launcher = fragment.registerForActivityResult( new ActivityResultContracts.RequestMultiplePermissions(), this::onResult); 

} 

public void request() { if (isGranted()) { onGranted.run(); } else if (shouldShowRationale()) { new MaterialAlertDialogBuilder(fragment.requireContext()) _/* ... title, rationale, Continue -> launch */ .show();_ } else { launcher.launch(permissions); } } 

java 

private void onResult(Map<String, Boolean> results) { if (results.containsValue(Boolean.TRUE)) onGranted.run(); else onDenied(); } 

7 

Android Mobile Programming  ·  Session 6 

<!-- End of page 7 -->

---

**L E C T U R E 1** 

# **Fused location: accuracy versus battery** 


![](session-06-assets/session-06.pdf-0008-02.png)


Fuses GPS, Wi-Fi, cell towers and sensors in Play services 

|**Priority**|**Typical accuracy**|**Battery**|
|---|---|---|
|PRIORITY_HIGH_ACCURACY|Most precise, uses GPS|Highest|
|PRIORITY_BALANCED_POWER_ACCURACY|About 100 m|Medium|
|PRIORITY_LOW_POWER|About 10 km|Low|
|PRIORITY_PASSIVE|Only fixes other apps asked for|Near zero|



Pick the lowest priority the feature can live with 

8 

Android Mobile Programming  ·  Session 6 

<!-- End of page 8 -->

---

**L E C T U R E 1** 

# **Getting the current position** 

One fresh fix: getCurrentLocation 

The result can be null: handle it Updates over time: requestLocationUpdates with a callback 

In Kotlin: a suspend fun wraps the callback 


![](session-06-assets/session-06.pdf-0009-05.png)


java 

public interface Callback { void onLocation(@Nullable Location location); _// null: no fix_ } @SuppressLint("MissingPermission") @MainThread public CancellationTokenSource currentLocation(Callback callback) { CancellationTokenSource cancellation = new CancellationTokenSource(); client.getCurrentLocation( Priority.PRIORITY_BALANCED_POWER_ACCURACY, cancellation.getToken()) .addOnSuccessListener(callback::onLocation) .addOnFailureListener(error -> callback.onLocation(null)); return cancellation; _// caller cancels it in onDestroyView_ } _// ChatFragment.shareLocation(): null -> Snackbar, else // viewModel.sendLocation(location.getLatitude(), location.getLongitude())_ 

9 

Android Mobile Programming  ·  Session 6 

<!-- End of page 9 -->

---

**L E C T U R E 1** 

# **Geocoding: addresses and coordinates** 


![](session-06-assets/session-06.pdf-0010-02.png)


Forward: address to Address with lat and lng 

Reverse: getFromLocation(lat, lng, 1, listener) 

API 33+ has a listener; older versions block, so use an executor 

java 

_// Not in the reference: send a typed place as a LOCATION message_ void firstMatch(Geocoder geocoder, String query, Consumer<Address> onResult) { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) { geocoder.getFromLocationName(query, 1, list -> onResult.accept(list.isEmpty() ? null : list.get(0))); } else { ioExecutor.execute(() -> { try { @SuppressWarnings("deprecation") List<Address> list = geocoder.getFromLocationName(query, 1); onResult.accept(list == null || list.isEmpty() ? null : list.get(0)); } catch (IOException e) { onResult.accept(null); } }); } } 

_// if (Geocoder.isPresent()) firstMatch(new Geocoder(context, Locale.getDefault()), //         "Ben Thanh Market, Ho Chi Minh City", address -> { /* ... */ });_ 

10 

Android Mobile Programming  ·  Session 6 

<!-- End of page 10 -->

---

**L E C T U R E 1** 

# **A location message on a map** 


![](session-06-assets/session-06.pdf-0011-02.png)


play-services-maps plus an API key in the manifest 

SupportMapFragment inside a FragmentContainerView 

Safe Args carry the message's latitude and longitude 

public class LocationMapFragment extends Fragment implements OnMapReadyCallback { private LocationMapFragmentArgs args; @Override public void onViewCreated(@NonNull View view, Bundle state) { _// ... super, binding, coordinates text, "Open in Maps"_ args = LocationMapFragmentArgs.fromBundle(requireArguments()); SupportMapFragment mapFragment = (SupportMapFragment) getChildFragmentManager().findFragmentById(R.id.map); if (mapFragment != null) mapFragment.getMapAsync(this); 

} 

java 

@Override 

public void onMapReady(@NonNull GoogleMap map) { LatLng position = new LatLng(args.getLatitude(), args.getLongitude()); map.addMarker(new MarkerOptions().position(position) .title(getString(R.string.location_marker))); map.moveCamera(CameraUpdateFactory.newLatLngZoom(position, 16f)); map.getUiSettings().setZoomControlsEnabled(true); } 

11 

Android Mobile Programming  ·  Session 6 

<!-- End of page 11 -->

---

**L E C T U R E 1** 

# **Routes, polylines and nearby places** 

**Routes and polylines** 

addPolyline() with the route points Points come from the Routes API, called by a server 


![](session-06-assets/session-06.pdf-0012-04.png)


**Nearby places** 

Your own data: filter it by distance Google data: Places SDK, Nearby Search Places calls are billed per request 

Decode the encoded polyline with PolyUtil.decode 

**The Maps SDK draws; other Google APIs supply the data** 

12 

Android Mobile Programming  ·  Session 6 

<!-- End of page 12 -->

---

**L E C T U R E 1** 

# **Photos: camera and photo picker** 


![](session-06-assets/session-06.pdf-0013-02.png)


Photo picker: no permission, Android 11+ and backported CameraX: Preview and ImageCapture use cases, needs CAMERA Choose the picker unless you need your own camera UI 

java 

_// ChatFragment: the system photo picker, no permission needed_ private final ActivityResultLauncher<PickVisualMediaRequest> pickImage = registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), (Uri uri) -> { if (uri != null) viewModel.sendImage(uri); }); 

_// The system camera app writes into a FileProvider URI_ private final ActivityResultLauncher<Uri> takePicture = registerForActivityResult(new ActivityResultContracts.TakePicture(), saved -> { Uri uri = pendingCameraUri; pendingCameraUri = null; 

if (Boolean.TRUE.equals(saved) && uri != null) viewModel.sendImage(uri); 

}); 

_// Not in the reference: CameraX for your own camera screen_ cameraProvider.bindToLifecycle(getViewLifecycleOwner(), CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture); 

13 

Android Mobile Programming  ·  Session 6 

<!-- End of page 13 -->

---

**L E C T U R E 1** 

# **Audio, video and drawing on a Canvas** 


![](session-06-assets/session-06.pdf-0014-02.png)


|**Task**|**API**|**Watch out for**|
|---|---|---|
|Record audio|MediaRecorder|RECORD_AUDIO; callrelease()|
|Play audio|MediaPlayeror Media3 ExoPlayer|prepareAsync, release inonStop|
|Play video|Media3 ExoPlayer withPlayerView|Survive rotation in a ViewModel|
|Draw 2D|CustomView,onDraw(Canvas)|No allocation inonDraw|



Chat app voice messages: AudioRecorder and AudioPlayer in data.media 

14 

Android Mobile Programming  ·  Session 6 

<!-- End of page 14 -->

---


![](session-06-assets/session-06.pdf-0015-00.png)



![](session-06-assets/session-06.pdf-0015-01.png)


**A N D R O I D M O B I L E P R O G R A M M I N G** 

**Break: 10 minutes** 

<!-- End of page 15 -->

---


![](session-06-assets/session-06.pdf-0016-00.png)



![](session-06-assets/session-06.pdf-0016-01.png)


**P A R T 2** 

**The phone's apps and security** Calls, SMS, email and sharing · Keystore · Token auth Transport security · R8 · OWASP Mobile Top 10 · MASVS 

**02** 

16 

<!-- End of page 16 -->

---

**L E C T U R E 2** 

# **Calls, maps and sharing through intents** 


![](session-06-assets/session-06.pdf-0017-02.png)


ACTION_DIAL and ACTION_SENDTO: no permission needed Share with ACTION_SEND and Intent.createChooser Catch ActivityNotFoundException: tablets may lack a dialler 

_// ContactsFragment.onCall: no CALL_PHONE permission needed_ startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + user.getPhone()))); _// LocationMapFragment.openInMapsApp(): hand the coordinates on_ Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + lat + "," + lng + "?q=" + lat + "," + lng)); try { startActivity(intent); } catch (ActivityNotFoundException e) { Snackbar.make(binding.getRoot(), R.string.error_no_maps_app, Snackbar.LENGTH_LONG).show(); } _// Not in the reference: share a message's text_ startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND) .setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)); 

java 

17 

Android Mobile Programming  ·  Session 6 

<!-- End of page 17 -->

---

**L E C T U R E 2** 

# **Encrypting the token with the Keystore** 


![](session-06-assets/session-06.pdf-0018-02.png)


The Keystore holds keys, not your data 

AES-256 GCM key generated inside; it cannot be exported Store Base64(IV + ciphertext) in SharedPreferences 

java 

private SecretKey getOrCreateKey() throws GeneralSecurityException { KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE); keyStore.load(null); _// try/catch IOException elided_ KeyStore.Entry entry = keyStore.getEntry(KEY_ALIAS, null); if (entry instanceof KeyStore.SecretKeyEntry) { return ((KeyStore.SecretKeyEntry) entry).getSecretKey(); } KeyGenerator generator = KeyGenerator.getInstance( KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE); generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT) .setBlockModes(KeyProperties.BLOCK_MODE_GCM) .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE) .setKeySize(256).build()); return generator.generateKey(); } _// saveSession(token, userId): Cipher.getInstance("AES/GCM/NoPadding"), // init(ENCRYPT_MODE, getOrCreateKey()), blob = cipher.getIV() + doFinal(...)_ 

18 

Android Mobile Programming  ·  Session 6 

<!-- End of page 18 -->

---

**L E C T U R E 2** 

# **Token-based authentication** 

Log in once; the server returns a signed token Send Authorization: Bearer on every request 

The server checks the token on every call 

A 401 means: clear the token, show login 


![](session-06-assets/session-06.pdf-0019-05.png)



![](session-06-assets/session-06.pdf-0019-06.png)


19 

Android Mobile Programming  ·  Session 6 

<!-- End of page 19 -->

---

**L E C T U R E 2** 

# **Adding the token with an OkHttp interceptor** 


![](session-06-assets/session-06.pdf-0020-02.png)


One place adds the header for every Retrofit call Read the token from memory, not from disk React to 401 in one place 

In Kotlin: SessionEvents is a MutableSharedFlow the app collects 

java 

public class AuthInterceptor implements Interceptor { _// ... final fields tokenStore and sessionEvents, constructor_ @NonNull @Override public Response intercept(@NonNull Chain chain) throws IOException { String token = tokenStore.token(); _// cached after first read_ Request request = token != null ? chain.request().newBuilder() .header("Authorization", "Bearer " + token).build() : chain.request(); 

Response response = chain.proceed(request); 

if (response.code() == 401 && token != null) { sessionEvents.notifyExpired(); } return response; } 

} 

20 

Android Mobile Programming  ·  Session 6 

<!-- End of page 20 -->

---

**L E C T U R E 2** 

# **Transport security** 

Cleartext HTTP is blocked by default since API 28 Allow it only for the local demo server, in debug Pinning is possible but risky: plan key rotation 


![](session-06-assets/session-06.pdf-0021-03.png)


xml 

_<!-- res/xml/network_security_config.xml in the reference -->_ <network-security-config> <base-config cleartextTrafficPermitted="false" /> <domain-config cleartextTrafficPermitted="true"> <domain includeSubdomains="false">10.0.2.2</domain> <domain includeSubdomains="false">localhost</domain> <domain includeSubdomains="false">127.0.0.1</domain> </domain-config> </network-security-config> 

_<!-- AndroidManifest.xml -->_ <application android:networkSecurityConfig="@xml/network_security_config"> 

21 

Android Mobile Programming  ·  Session 6 

<!-- End of page 21 -->

---

**L E C T U R E 2** 

# **Code shrinking and obfuscation with R8** 


![](session-06-assets/session-06.pdf-0022-02.png)


isMinifyEnabled = true in the release build type 

Keep rules for code used by reflection 

Slows reverse engineering; does not hide secrets 

Restrict the Maps API key in Cloud console 


![](session-06-assets/session-06.pdf-0022-07.png)


22 

Android Mobile Programming  ·  Session 6 

<!-- End of page 22 -->

---

**L E C T U R E 2** 

# **OWASP Mobile Top 10 (2024)** 


![](session-06-assets/session-06.pdf-0023-02.png)


|**ID**|**Risk**|**ID**|**Risk**|
|---|---|---|---|
|M1|Improper credential usage|M6|Inadequate privacy controls|
|M2|Inadequate supply chain security|M7|Insufficient binary protections|
|M3|Insecure authentication or authorization|M8|Security misconfiguration|
|M4|Insufficient input or output validation|M9|Insecure data storage|
|M5|Insecure communication|M10|Insufficient cryptography|



### Today covered M1, M3, M5, M7, M8, M9 and M10 

23 

Android Mobile Programming  ·  Session 6 

<!-- End of page 23 -->

---

**L E C T U R E 2** 

# **MASVS: what a secure app must satisfy** 


![](session-06-assets/session-06.pdf-0024-02.png)


|**Group**|**Asks**|**Group**|**Asks**|
|---|---|---|---|
|STORAGE|Sensitive data stored securely|PLATFORM|Safe use of IPC and WebViews|
|CRYPTO|Strong, standard cryptography|CODE|Updated deps, validated input|
|AUTH|Sound login and sessions|RESILIENCE|Resists tampering and analysis|
|NETWORK|Secure, verified connections|PRIVACY|Minimal data, user control|



MASTG: the testing guide that checks each control 

24 

Android Mobile Programming  ·  Session 6 

<!-- End of page 24 -->

---

**L E C T U R E 2** 

# **Case study: reviewing the Chat app reference** 


![](session-06-assets/session-06.pdf-0025-02.png)


**What the reference already does** 

Keystore AES key, token ciphertext only (M9, STORAGE) 

allowBackup="false"; no token in logs (M6, STORAGE) 

Cleartext limited to local hosts (M5, NETWORK) Maps key in local.properties, not committed (M1) 

## **What a release still needs** 

HTTPS and wss://; drop the cleartext hosts (M5, M8) 

Key restricted to package and SHA-1 (M1) Token-protected media URLs (M3, PRIVACY) Dial intent wrapped in a try (PLATFORM) 

**Review against a checklist before the deadline** 

25 

Android Mobile Programming  ·  Session 6 

<!-- End of page 25 -->

---

**L E C T U R E 2** 

# **Quiz: five questions** 

1. Location denied twice on Android 13: what does launch do? 

3. Share "where I am" in a chat: which location priority? 


![](session-06-assets/session-06.pdf-0026-04.png)


   2. Which permission does the photo picker need? 

   4. Where should a login token be stored? 

5. Does R8 protect an API key shipped in the APK? 

26 

Android Mobile Programming  ·  Session 6 

<!-- End of page 26 -->

---


![](session-06-assets/session-06.pdf-0027-00.png)



![](session-06-assets/session-06.pdf-0027-01.png)


**P A R T 3** 

**Chat app demos and exercise** Demos: location · photo and voice · token · Chat app code Exercise: Location and maps, with two Chat app samples 

**03** 

27 

<!-- End of page 27 -->

---

**E X E R C I S E** 

# **Demo 1: a location message and the map** 


![](session-06-assets/session-06.pdf-0028-02.png)


Manifest: the location permissions and ${MAPS_API_KEY} 

locationPermission is a field in ChatFragment 

An shares a location as "Approximate"; coarse is enough 

LocationProvider and the null check in shareLocation() 

Bình opens the map and is never asked for location 

Deny twice: no dialog, and the Snackbar offers "Settings" 

28 

Android Mobile Programming  ·  Session 6 

<!-- End of page 28 -->

---

**E X E R C I S E** 

# **Chat app code: the Maps key and location permissions** 


![](session-06-assets/session-06.pdf-0029-02.png)


Manifest: ACCESS_FINE_LOCATION and ACCESS_COARSE_LOCATION The key lives in local.properties, never in Git 

Gradle passes it to the manifest as ${MAPS_API_KEY} 

_// app/build.gradle.kts_ import java.util.Properties val localProperties = Properties().apply { val file = rootProject.file("local.properties") if (file.exists()) file.inputStream().use { load(it) } } val mapsApiKey = localProperties.getProperty("MAPS_API_KEY") ?: "" android { defaultConfig { _// ... applicationId, minSdk, targetSdk_ buildConfigField("boolean", "HAS_MAPS_KEY", mapsApiKey.isNotBlank().toString()) manifestPlaceholders["MAPS_API_KEY"] = mapsApiKey } buildFeatures { buildConfig = true } } _// AndroidManifest.xml, inside <application>: // <meta-data android:name="com.google.android.geo.API_KEY" //     android:value="${MAPS_API_KEY}" />_ 


![](session-06-assets/session-06.pdf-0029-06.png)


<!-- Start of picture text -->
kotlin<br><!-- End of picture text -->

29 

Android Mobile Programming  ·  Session 6 

<!-- End of page 29 -->

---

**E X E R C I S E** 

# **Demo 2: photo and voice messages** 

No media or storage permission in the manifest 

MediaFiles.importImage: copy, resize, EXIF rotation 

Record a voice message; a quick tap is "too short" 


![](session-06-assets/session-06.pdf-0030-05.png)


"Gallery" opens the photo picker with no dialog 

"Camera": the CAMERA dialog comes first 

Bình plays it; recorder and player are released 

30 

Android Mobile Programming  ·  Session 6 

<!-- End of page 30 -->

---

**E X E R C I S E** 

# **Chat app code: recording a voice message** 


![](session-06-assets/session-06.pdf-0031-02.png)


AudioRecorder in data.media; the caller holds RECORD_AUDIO 

_// start(): open the microphone and record to an .m4a file_ MediaRecorder mediaRecorder = 

java 

Build.VERSION.SDK_INT >= Build.VERSION_CODES.S 

Configure in order: source, format, encoder, file 

release() in finally, whatever happened 

? new MediaRecorder(context) : new MediaRecorder(); mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC); mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC); mediaRecorder.setOutputFile(file.getAbsolutePath()); mediaRecorder.prepare(); _// try: release on failure_ mediaRecorder.start(); 

_// stop(): always release; drop recordings that are too short_ try { 

mediaRecorder.stop(); _// throws after a very short tap_ return duration >= MIN_DURATION_MS 

   - ? new Recording(file.getAbsolutePath(), duration) : null; 

- } catch (RuntimeException e) { return null; 

- } finally { mediaRecorder.release(); 

} 

31 

Android Mobile Programming  ·  Session 6 

<!-- End of page 31 -->

---

**E X E R C I S E** 

# **Demo 3: the token in the Keystore** 

Log in: Logcat shows BASIC lines and no token 

Refresh: AuthInterceptor adds the header 


![](session-06-assets/session-06.pdf-0032-04.png)


chatapp_session.xml: the token is Base64 ciphertext 

Restart the server with a new secret: 401, then login 

Optional: decode a JWT at jwt.io 

32 

Android Mobile Programming  ·  Session 6 

<!-- End of page 32 -->

---

**E X E R C I S E** 

# **Chat app code: encrypting and decrypting the token** 


![](session-06-assets/session-06.pdf-0033-02.png)


The rest of TokenStore: the two halves slide 18 trimmed Store the IV in front of the ciphertext; it is not secret Decrypt once, then keep the token in memory 

_// saveSession(token, userId): encrypt, store IV + ciphertext_ Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey()); byte[] ciphertext = cipher.doFinal( token.getBytes(StandardCharsets.UTF_8)); byte[] iv = cipher.getIV(); _// 12 random bytes_ byte[] blob = new byte[iv.length + ciphertext.length]; System.arraycopy(iv, 0, blob, 0, iv.length); System.arraycopy(ciphertext, 0, blob, iv.length, ciphertext.length); prefs.edit().putString(KEY_TOKEN, Base64.encodeToString(blob, Base64.NO_WRAP)).apply(); 

java 

_// token(): split the IV off again, then decrypt_ byte[] stored = Base64.decode(encoded, Base64.NO_WRAP); byte[] iv = Arrays.copyOfRange(stored, 0, IV_LENGTH_BYTES); byte[] data = Arrays.copyOfRange( stored, IV_LENGTH_BYTES, stored.length); Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(TAG_LENGTH_BITS, iv)); String token = new String(cipher.doFinal(data), StandardCharsets.UTF_8); 

33 

Android Mobile Programming  ·  Session 6 

<!-- End of page 33 -->

---

**E X E R C I S E** 

# **Task and starter project** 


![](session-06-assets/session-06.pdf-0034-02.png)


**Task (core)** 

Request location at runtime; handle grant and denial 

Show the device position on a Google Map Add a marker for each restaurant 

## **Starter project (LMS)** 

Food Review with a stub RestaurantMapFragment 

Bundled seed JSON with latitude and longitude 

Maps dependency added; put your key in local.properties 

**Use your own Food Review app if you prefer, and copy the coordinates** 

34 

Android Mobile Programming  ·  Session 6 

<!-- End of page 34 -->

---

**E X E R C I S E** 

# **Acceptance checklist** 

Map opens and shows every restaurant marker 

Grant: blue dot and camera moves to your position 

Repeat denial: message offers to open Settings 


![](session-06-assets/session-06.pdf-0035-05.png)


Permission requested only after tapping "My position" 

Deny: map still works, a message explains why 

Rotation keeps the map and causes no crash 

35 

Android Mobile Programming  ·  Session 6 

<!-- End of page 35 -->

---

**E X E R C I S E** 

# **Chat app sample: a map with a marker per place** 


![](session-06-assets/session-06.pdf-0036-02.png)


Observe the places only after getMapAsync returns the map One MarkerOptions per place; clear() first on every update Fit the camera to all markers with LatLngBounds 

mapFragment.getMapAsync(googleMap -> { map = googleMap; viewModel.places().observe(getViewLifecycleOwner(), this::showPlaces); }); private void showPlaces(List<SharedPlace> places) { map.clear(); _// no duplicate markers_ if (places.isEmpty()) return; _// empty bounds throw_ LatLngBounds.Builder bounds = new LatLngBounds.Builder(); for (SharedPlace p : places) { LatLng point = new LatLng(p.latitude(), p.longitude()); map.addMarker(new MarkerOptions().position(point) .title(p.senderName())); bounds.include(point); } map.moveCamera(CameraUpdateFactory.newLatLngBounds( bounds.build(), 120)); _// padding in pixels_ } 

java 

36 

Android Mobile Programming  ·  Session 6 

<!-- End of page 36 -->

---

**E X E R C I S E** 

# **Chat app sample: show my position after the user allows it** 


![](session-06-assets/session-06.pdf-0037-02.png)


Ask when the user taps "My position", never in onCreate 

Granted: check again, then setMyLocationEnabled(true ) 

_// A field, so it registers before the fragment starts_ private final ActivityResultLauncher<String[]> askLocation = registerForActivityResult(new RequestMultiplePermissions(), result -> { 

if (result.containsValue(true)) showMyPosition(); else Snackbar.make(binding.getRoot(), R.string.position_hidden, Snackbar.LENGTH_LONG).show(); 

java 

}); 

Denied: keep the map and markers, explain with a Snackbar 

binding.myPositionButton.setOnClickListener(v -> askLocation.launch( new String[] {ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION})); private void showMyPosition() { if (map != null && ContextCompat.checkSelfPermission( requireContext(), ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) { map.setMyLocationEnabled(true); _// the blue dot_ 

} } 

37 

Android Mobile Programming  ·  Session 6 

<!-- End of page 37 -->

---

**E X E R C I S E** 

# **Stretch task and work time** 

Stretch: pick a photo with the photo picker Keep it after restart: copy the image or persist the URI 


![](session-06-assets/session-06.pdf-0038-03.png)


Show it on the restaurant detail screen 

Work time: 45 minutes, until 2:50 

38 

Android Mobile Programming  ·  Session 6 

<!-- End of page 38 -->

---

**E X E R C I S E** 

# **Code review: what we look for** 

Launcher registered as a field, not in a listener 

Location code in a ViewModel or repository 


![](session-06-assets/session-06.pdf-0039-04.png)


Denial handled; markers shown without permission 

Location result checked for null 

API key in local.properties, not committed 

39 

Android Mobile Programming  ·  Session 6 

<!-- End of page 39 -->

---

**E X E R C I S E** 

# **Summary and before Session 7** 

Today: permissions, location, maps, media, intents, security 

Chat app teams: shared repo and API contract this week 

Next: Session 7: testing, performance, release 


![](session-06-assets/session-06.pdf-0040-05.png)


Finish the exercise core task and push it 

Read: "Test apps on Android", "Fundamentals of testing" 

Chat app due on the date announced on the LMS; presented in Session 8 

40 

Android Mobile Programming  ·  Session 6 

<!-- End of page 40 -->

---

