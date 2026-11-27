# PornPhone

App Android quản lý bán hàng, bảo hành và sửa chữa cho shop điện thoại. Dữ liệu nằm trên máy, sao lưu và đồng bộ qua Google Drive của chính shop.

Tải APK và xem giới thiệu: <https://pphone.choimaytau.com/>

<p>
  <img src="app/screenshots/01_home.png" width="200" alt="Tổng quan">
  <img src="app/screenshots/20_order.png" width="200" alt="Đơn bán hàng">
  <img src="app/screenshots/07_repair_detail.png" width="200" alt="Phiếu sửa">
  <img src="app/screenshots/15_scan_found.png" width="200" alt="Quét IMEI">
</p>

## Tính năng

- **Kho máy**: nhập máy theo IMEI/serial, quét bằng camera (ML Kit đọc mã vạch và chữ), theo dõi vốn trong kho.
- **Bán hàng**: đơn nhiều sản phẩm, phụ kiện, gói gia hạn bảo hành, thu máy cũ, đặt cọc, trả góp, mã VietQR để khách chuyển khoản.
- **Bảo hành**: theo dõi hạn bảo hành từng máy, nhắc máy sắp hết hạn.
- **Sửa chữa**: phiếu nhận máy, linh kiện, trạng thái sửa, báo máy chờ khách lấy.
- **In ấn**: phiếu bảo hành, hóa đơn, tem dán máy (in trực tiếp hoặc chia sẻ ảnh/PDF).
- **Báo cáo**: doanh thu, lợi nhuận, chốt ngày.
- **Nhiều người dùng**: chủ shop và nhân viên, khóa bằng PIN, phân quyền.
- **Sao lưu & đồng bộ**: tự sao lưu lên Google Drive (quyền `drive.file`), đồng bộ nhiều máy trong shop.
- Giao diện sáng/tối, Material 3.

Bản miễn phí giới hạn 20 máy trong kho; Gói Pro mở khóa bằng mã ký offline (`license/License.kt`).

## Build

Yêu cầu: Android Studio bản mới (AGP 9.4, Kotlin 2.4), JDK 17+. App chạy trên Android 10+ (`minSdk 29`), chỉ build ABI `arm64-v8a`.

```bash
./gradlew assembleDebug
```

Chạy test (gồm test ảnh chụp màn hình bằng Roborazzi/Robolectric):

```bash
./gradlew testDebugUnitTest
```

Bản release cần file `keystore.properties` ở thư mục gốc (đã gitignore). Xem [docs/release.md](docs/release.md).

## Nếu bạn fork để phát hành bản riêng

App gắn với hạ tầng của bản gốc ở ba chỗ, cần đổi khi bạn ký APK bằng key của mình:

1. **Google Drive**: OAuth client gắn với package + SHA-1 chứng chỉ ký. Tạo client Android riêng trên Google Cloud theo [docs/google-drive-setup.md](docs/google-drive-setup.md), nên đổi cả `applicationId`.
2. **Tự cập nhật**: `RELEASES` trong `update/Updates.kt` trỏ tới `apk.choimaytau.com`. Đổi sang nơi bạn đăng APK.
3. **Mã Pro**: chạy `tools/license.sh init` để tạo khóa riêng, dán khóa công khai vào `LICENSE_PUBLIC_KEY` trong `license/License.kt`.

## Công nghệ

Kotlin, Jetpack Compose (Material 3), Navigation 3, Room, WorkManager, CameraX, ML Kit, ZXing, Google Identity (Drive REST).

## Giấy phép

[MIT](LICENSE). Font Be Vietnam Pro trong `app/src/main/res/font` dùng giấy phép SIL Open Font License 1.1.
