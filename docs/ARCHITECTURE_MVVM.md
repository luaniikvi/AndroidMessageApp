# Kiến trúc MVVM của module `:app`

Tài liệu này mô tả cấu trúc chuẩn Android Studio cho APK chính (`:app`). Các module
`android/foundation`, `android/feature`, `android/demo` vẫn theo cấu trúc shell/port đã chốt trong
[ARCHITECTURE.md](ARCHITECTURE.md); phạm vi ở đây là lớp UI legacy của `:app` và tầng dữ liệu cục bộ.

## 1. Cây package

```text
com.example.androidmessageapp
├── common/                     # Kiểu dùng chung, không phụ thuộc Android UI
│   ├── Callback.java           # void onResult(Result<T>)
│   ├── Event.java              # giá trị dùng một lần (Toast/navigation)
│   ├── Result.java             # success(value) | failure(ErrorCode)
│   ├── TimeFormatter.java
│   └── UiState.java            # IDLE/LOADING/SUCCESS/ERROR + data + ErrorCode
├── domain/                     # Logic nghiệp vụ, không import Android
│   ├── ConversationType.java
│   ├── ErrorCode.java          # NOT_FOUND, INVALID_INPUT, SELF_ACTION, ALREADY_EXISTS, STORAGE, UNKNOWN
│   ├── model/                  # User, Message, Conversation (immutable, equals cho DiffUtil)
│   ├── repository/             # Port: UserRepositoryPort, MessageRepositoryPort, ...
│   └── usecase/                # GetConversations, GetMessages, SendMessage, AddFriend
├── data/                       # Triển khai nguồn dữ liệu
│   ├── local/                  # AppDatabase, dao/, entity/, LegacyCredentialMigration
│   ├── mapper/                 # Entity → domain model
│   └── repository/             # UserRepository, MessageRepository, ConversationRepository, FriendRepository
├── di/
│   └── AppContainer.java       # Composition root: DAO → repository → use case, một executor I/O
├── shell/                      # Application/Bootstrap/push của APK production
└── ui/
    ├── common/                 # BaseActivity, BaseViewModel, ViewModelFactory, MessagePresenter
    ├── conversations/          # ConversationsActivity + ConversationsViewModel + ConversationAdapter
    ├── chat/                   # ChatActivity + ChatViewModel + MessageAdapter
    └── addfriend/              # AddFriendActivity + AddFriendViewModel
```

## 2. Luồng một thao tác

```text
View (Activity/Adapter)
  │  sự kiện người dùng (click, text)
  ▼
ViewModel         giữ trạng thái màn hình, chống kết quả cũ bằng "generation"
  │  gọi use case, nhận callback trên worker
  ▼
UseCase           kiểm tra rule (rỗng, giới hạn 4000 code point, tự kết bạn, đã là bạn)
  │
  ▼
RepositoryPort    interface thuần Java ở domain/repository
  │  triển khai thật trong data/repository, chạy SQL trên executor
  ▼
Room (data/local)
```

Quy tắc bắt buộc:

1. **View không truy vấn dữ liệu.** Activity chỉ đọc `LiveData<UiState<T>>`, gọi hàm ViewModel và
   điều hướng. Không `new Repository(...)`, không gọi DAO, không `Toast` nghiệp vụ trong listener.
2. **ViewModel không giữ Activity/Context.** Nó nhận use case + `Executor main` qua constructor; mọi
   lần ghi `LiveData` đi qua `BaseViewModel.post(...)` nên không có `setValue` ngoài main thread.
3. **Nghiệp vụ nằm ở use case**, không ở Activity và không ở Adapter. `SendMessage` sở hữu giới hạn
   1–4000 code point; `AddFriend` sở hữu thứ tự kiểm tra email → người dùng → tự kết bạn → đã là bạn
   → ghi quan hệ hai chiều → tạo hội thoại DIRECT.
4. **Không chặn main thread.** `AppDatabase` không còn `allowMainThreadQueries()`; mọi đọc/ghi chạy
   trên `AppContainer.io()`.
5. **Lỗi là dữ liệu.** Repository/use case trả `Result.failure(ErrorCode)`; ViewModel đặt vào
   `UiState.error(...)` và `Event<ErrorCode>` cho thông báo một lần. View ánh xạ `ErrorCode` sang
   string resource, không tự sinh câu lỗi.
6. **Một composition root.** `di/AppContainer` là nơi duy nhất dựng DAO → repository → use case;
   `BaseActivity.container()` tạo lazy và `ViewModelFactory` bơm vào ViewModel.

## 3. Thêm màn hình mới

1. Tạo `domain/model` (immutable, có `equals`) + `domain/repository/*Port` nếu cần nguồn mới.
2. Viết use case trong `domain/usecase`, trả `Callback<T>`; mọi rule đặt ở đây.
3. Triển khai repository trong `data/repository` (nhận `Executor io`), thêm mapper nếu cần.
4. Đăng ký trong `di/AppContainer`.
5. Tạo `ui/<feature>/<Name>ViewModel` kế thừa `BaseViewModel` và `ui/<feature>/<Name>Activity` kế
   thừa `BaseActivity`; dùng `ViewModelFactory` + `UiState` + `Event`.
6. Khai báo Activity trong manifest của biến thể tương ứng (`src/debug/AndroidManifest.xml` cho màn
   chỉ có ở debug) và thêm string resource.

## 4. Kiểm tra

```powershell
# Unit test logic (JVM, không cần thiết bị)
.\gradlew.bat :app:testDebugUnitTest

# Build + lint
.\gradlew.bat :app:assembleDebug :app:assembleRelease :app:lintDebug

# Compile test instrumentation của APK chính
.\gradlew.bat :app:assembleDebugAndroidTest
```

Test hiện có: `domain/usecase/UseCaseTest` (14), `common/CommonTypesTest` (6),
`ui/conversations/ConversationsViewModelTest` (4), `ui/chat/ChatViewModelTest` (5),
`data/local/LegacyCredentialMigrationAndroidTest` (instrumentation, đọc schema Room v1/v2 từ
`app/schemas/com.example.androidmessageapp.data.local.AppDatabase`).
