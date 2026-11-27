# Ký và phát hành bản release

Agent tiếp tục công việc: đọc [RELEASE_HANDOFF.md](../RELEASE_HANDOFF.md) để có đầy đủ cấu hình hiện tại, lệnh build/kiểm tra và nơi lưu APK công khai.

Bản gửi cho shop phải là **bản release đã ký**, không phải `*-debug.apk`. Bản debug cho phép đọc toàn bộ dữ liệu shop qua `adb run-as`, chạy chậm hơn và ký bằng key debug của máy Mac này.

## 1. Tạo key ký (làm 1 lần, giữ mãi)

Máy Mac này không có Java trên PATH: dùng `keytool` đi kèm Android Studio, `"/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool"`.

```bash
keytool -genkeypair -v -keystore ~/keys/phonewarranty.jks -alias phonewarranty -keyalg RSA -keysize 4096 -validity 36500
```

**Mất file `.jks` hoặc mật khẩu thì không bao giờ cập nhật được app trên máy shop đã cài** (Android từ chối bản ký bằng key khác, shop phải gỡ app và mất dữ liệu chưa sao lưu). Cất bản sao file `.jks` và mật khẩu ở 2 nơi an toàn, ngoài máy này.

## 2. Khai báo key cho Gradle

Tạo file `keystore.properties` ở thư mục gốc project (đã nằm trong `.gitignore`, không được commit):

```properties
storeFile=/Users/<bạn>/keys/phonewarranty.jks
storePassword=...
keyAlias=phonewarranty
keyPassword=...
```

Không có file này thì `assembleRelease` vẫn chạy nhưng ra APK **chưa ký**, không cài được.

## 3. Đăng ký SHA-1 bản release với Google Drive

Client release đã được đăng ký trong project `phonemanage` ngày 22/10/2026; xem trạng thái và client ID trong [google-drive-setup.md](google-drive-setup.md). OAuth đã **In production**, Branding đã được Google xác minh và xuất bản.

```bash
keytool -list -v -keystore ~/keys/phonewarranty.jks -alias phonewarranty | grep SHA1
```

Tạo thêm 1 OAuth client **Android** như bước 4 của [google-drive-setup.md](google-drive-setup.md), dán SHA-1 này. Thiếu bước này, bản release báo *App chưa được cấu hình Google Cloud* khi kết nối Drive.

## 4. Build

1. Tăng `versionCode` (bắt buộc, mỗi bản +1) và `versionName` trong `app/build.gradle.kts`.
2. Chạy:

```bash
./gradlew testDebugUnitTest lintRelease assembleRelease
```

3. APK ở `app/build/outputs/apk/release/app-release.apk`. Kiểm tra chữ ký, SHA-1 in ra phải trùng SHA-1 ở bước 3:

```bash
PATH="/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin:$PATH" ~/Library/Android/sdk/build-tools/36.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

4. Đổi tên thành `PhoneWarranty-<versionName>.apk` khi gửi shop.

5. Cài đúng APK release trên máy thật có Google Play services, thử kết nối Drive, sao lưu, khôi phục trên máy thử và đồng bộ hai máy. Test tự động không thay thế được bước OAuth/Drive thật này. Bản hiện tại hỗ trợ Android 10 trở lên, chỉ ABI `arm64-v8a`.

6. Upload APK lên R2, tải lại để đối chiếu, rồi mới ghi `latest.json`: từ 0.9.0 app tự kiểm tra file này mỗi ngày, nên ghi nó là phát hành tới mọi shop. Lệnh cụ thể ở mục 7 của `RELEASE_HANDOFF.md`.

## Bản chuẩn bị ngày 22/10/2026

- APK: `dist/PornPhone-0.8.0-release.apk` (`versionCode = 8`), đã ký đúng SHA-1 release ở trên.
- Đã chạy thành công `testDebugUnitTest` (94 test), `lintRelease` (không lỗi; 21 cảnh báo, 6 gợi ý) và `assembleRelease` sau khi thêm liên kết chính sách quyền riêng tư.
- Đã ghi và xem ảnh màn chào sáng với liên kết quyền riêng tư. Lần ghi ảnh bổ sung `SyncScreenshotTest.welcome` được dừng vì ảnh tối có trạng thái đang tải bị kẹt trong vòng chờ animation của Robolectric/Roborazzi; không coi lần ghi ảnh này là kiểm tra đạt.
- SHA-256 APK: `e9ae3be625324d6286156295779de08b2455d1cee3ec76e1a20b3c95ff10c6dd`.
- Đã cài và mở bản APK này trên điện thoại CPH2791 (API 36). Chưa có kết quả kiểm thử Drive thật do agent xác nhận. Source đã có thay đổi ProGuard sau lượt build này; cần build lại trước khi phát hành bản tiếp theo. Cần sao lưu dữ liệu hiện có trước khi đổi bản cài hoặc chuyển các máy sang project mới.
