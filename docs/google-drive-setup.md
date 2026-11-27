# Cấu hình Google Drive cho app (làm 1 lần)

App sao lưu vào Google Drive của từng shop qua Google Identity (`AuthorizationClient`) với quyền `drive.file`.
Google chỉ cho app xin quyền khi đã có **OAuth client loại Android** khớp với package name và chứng chỉ ký (SHA-1) của APK.
Nếu chưa làm bước này, bấm "Kết nối Google Drive" sẽ báo: *App chưa được cấu hình Google Cloud*.

## Project đang dùng cho bản release

Đối chiếu trên Google Cloud ngày 22/10/2026:

- Project: **PhoneManage** — ID `phonemanage`, project number `228824615402`.
- Google Drive API: **Enabled**.
- OAuth Android: **PornPhone Release APK**, client ID `228824615402-cduane4av8b1pmskh1u04n8ndrua17ri.apps.googleusercontent.com`.
- Tên app trong OAuth: **PornPhone**; email hỗ trợ/liên hệ: `nguyen03092003@gmail.com`.
- Audience: **External**; scope duy nhất: `https://www.googleapis.com/auth/drive.file`.
- Publishing status: **In production**. Branding: **đã được Google xác minh và xuất bản**, đang hiển thị cho người dùng. Verification Center xác nhận không cần duyệt quyền nhạy cảm/hạn chế với scope hiện tại.
- Authorized domain: `choimaytau.com`, đã xác minh DNS bằng Google Search Console với tài khoản quản lý project.
- Trang chủ: <https://pphone.choimaytau.com/>; quyền riêng tư: <https://pphone.choimaytau.com/privacy.html>; điều khoản: <https://pphone.choimaytau.com/terms.html>.
- Client Android **P Phone** của project cũ `upload-lgrom` đã được xóa để đăng ký lại đúng package + SHA-1 release ở project mới. Việc này không chuyển các bản sao lưu cũ sang quyền truy cập của app mới.

App dùng `AuthorizationClient` trên Android, không nhúng Project ID/client ID và không đọc `google-services.json`; thay project ở Cloud không cần thay file JSON trong app.
Client mới chỉ đăng ký **SHA-1 release**. Bản debug cần client riêng nếu muốn thử Drive bằng bản debug.

### Website phục vụ OAuth

Ba trang tĩnh nằm trong `sites/pphone/dist/`. Ngày 22/10/2026, chủ app đã chọn chuyển landing page sang Cloudflare để Claude có thể tự deploy: hosting hiện tại là **Workers Static Assets**, Worker `pphone`, cấu hình `sites/pphone/wrangler.jsonc`. Hướng dẫn: [CLAUDE_DEPLOY_HANDOFF.md](../CLAUDE_DEPLOY_HANDOFF.md).
Subdomain `pphone.choimaytau.com` đã gắn trực tiếp với Worker và hoạt động qua HTTPS; không còn dùng CNAME trỏ `custom-domains.chatgpt.site`. Giữ TXT `google-site-verification` ở domain gốc để duy trì quyền sở hữu trong Search Console.
Bản Sites cũ `appgprj_6ad99f46c8b881918c1d35e378549383` vẫn giữ tại <https://pphone-choimaytau.fluffyspool10.chatgpt.site> để tham chiếu, nhưng đã gỡ custom domain. Các URL trang chủ/quyền riêng tư/điều khoản trong OAuth không đổi.

Bản APK đã thêm liên kết quyền riêng tư ở màn chào và màn Sao lưu & đồng bộ. Chưa kiểm thử đăng nhập, sao lưu/khôi phục Drive thật trên điện thoại sau khi đổi project; cần làm bước này trước khi gửi rộng cho shop.

## Thông tin app

| Mục | Giá trị |
|---|---|
| Package name | `com.xuannguyen.phonewarranty` |
| SHA-1 bản debug (máy Mac này, `~/.android/debug.keystore`) | `E8:CE:9D:C5:17:BF:C8:88:9F:C3:27:8B:F5:A2:8A:A6:45:37:AD:49` |
| SHA-1 bản release (`~/keys/phonewarranty.jks`) | `7F:33:2B:22:C9:17:79:4A:A1:B2:71:7D:46:0E:B2:6B:2E:1C:49:B7`. Cần 1 OAuth client Android riêng, xem [release.md](release.md) bước 3 |

## Các bước

1. Vào <https://console.cloud.google.com/> và tạo project mới, ví dụ `PhoneWarranty`.
2. **APIs & Services → Library**: tìm **Google Drive API** rồi bấm **Enable**.
3. **APIs & Services → OAuth consent screen** (Google Auth Platform):
   - User type: **External**
   - App name: tên app khách thấy khi cấp quyền, ví dụ "Quản lý bảo hành". Support email là email của bạn.
   - Scopes: chỉ thêm `.../auth/drive.file`. Đây là scope *không nhạy cảm*, không cần duyệt scope nhạy cảm; việc hoàn tất/xác minh Branding là bước riêng.
   - Branding: điền link trang giới thiệu app, chính sách quyền riêng tư và điều khoản trên domain bạn sở hữu; khai báo authorized domain. Xem [yêu cầu Branding của Google](https://support.google.com/cloud/answer/15549049?hl=en).
   - **Publishing status: In production** (Publish app). Nếu để *Testing* thì chỉ email trong danh sách test dùng được, và quyền hết hạn sau 7 ngày.
4. **APIs & Services → Credentials → Create credentials → OAuth client ID**:
   - Application type: **Android**
   - Package name: `com.xuannguyen.phonewarranty`
   - SHA-1: dán SHA-1 ở bảng trên
   - Bấm **Create**. Không cần tải file JSON về, app không đọc file này.
5. Mở app, vào **Thêm → Sao lưu & đồng bộ → Kết nối Google Drive**, chọn **tài khoản Google của shop** rồi bấm **Cho phép**.
   Máy đầu tiên kết nối (Drive còn trống) sẽ đưa dữ liệu của nó lên làm dữ liệu gốc của shop.

Đổi cấu hình trên Google Cloud có thể mất vài phút mới có hiệu lực.

## Khi đổi sang Cloud project khác

- Google không cho cùng cặp package + SHA-1 tồn tại ở hai project. Chỉ xóa đúng OAuth client cũ sau khi đã chuẩn bị project mới; giữ nguyên package và key ký để các bản release sau vẫn cập nhật được app.
- Trước khi chuyển, đồng bộ hết thay đổi giữa các máy và **Xuất file sao lưu (.zip)** ra nơi khác để cất giữ. Quyền `drive.file` giới hạn file theo app; không giả định project mới sẽ thấy thư mục/bản sao lưu do project cũ tạo dù dùng cùng tài khoản Google.
- Sau khi cấp quyền cho project mới, chọn máy có dữ liệu đầy đủ làm máy gốc, bấm **Sao lưu ngay** và kiểm tra file thực sự xuất hiện trên Drive. App hiện nhận diện shop đã tham gia theo email, nên chỉ kết nối lại cùng email không bảo đảm tạo một bản sao lưu đầy đủ ngay sau đổi project.
- Thử cho một máy khác tham gia bằng bản sao lưu mới, kiểm tra dữ liệu và đồng bộ hai chiều trước khi phát hành rộng. Giữ bản sao lưu cũ cho đến khi thử khôi phục thành công.
- Nếu chuyển từ APK debug sang release, hai bản ký bằng key khác nhau: Android không cho cài đè. Xuất và kiểm tra bản sao lưu trước khi gỡ bản debug.

## Cách dữ liệu được lưu

- Trên Drive của shop có thư mục **`PhoneWarranty Backup`**. Mỗi bản sao lưu là một file `PhoneWarranty-YYYY-MM-DD_HHmm.zip`, gồm database, logo và thông tin shop.
  Danh sách người dùng nằm trong database, nhưng mã PIN chỉ được lưu dạng mã băm PBKDF2, không lưu số PIN.
- App tự sao lưu khoảng 2 giờ sáng mỗi đêm khi có mạng và pin không yếu, và chỉ giữ **10 bản mới nhất**.
- Quyền `drive.file` chỉ cho app thấy file do chính app tạo. App không đọc được các file khác của shop.
- Khôi phục: app tự lưu bản hiện tại vào `files/before-restore.db` trong bộ nhớ riêng của app, thay dữ liệu, rồi tự khởi động lại.
- Ở chế độ trống (sau 3 lần nhập sai PIN), app không đọc và không ghi gì lên Drive.

## Nhiều máy dùng chung dữ liệu

Mọi máy của shop **đăng nhập cùng một tài khoản Google của shop**. Không dùng tài khoản riêng của từng nhân viên: với quyền `drive.file`, app không thấy file do tài khoản khác tạo.

- **Thêm máy, đổi máy, cài lại app**: mở app, chọn **Dùng dữ liệu shop có sẵn**, rồi đăng nhập tài khoản Google của shop. App tải bản sao lưu mới nhất, nhận tiếp các thay đổi, rồi hỏi mã PIN. Ai nhập PIN của người đó.
- **Đồng bộ** chạy khi mở app, khoảng 10 giây sau mỗi lần lưu, 15 phút một lần khi có mạng, và khi bấm **Đồng bộ ngay**. Máy bên kia thấy thay đổi trong lần đồng bộ kế tiếp của nó. Drive không báo ngay cho app khi có thay đổi, nên không có đồng bộ tức thì.
- Trong thư mục `PhoneWarranty Backup/sync/`:
  - mỗi máy ghi file thay đổi `c-<mã máy>-<ngày>.json` và file `d-<mã máy>.json` (tên máy, người dùng, lần cuối đồng bộ)
  - mỗi máy chỉ ghi file của chính nó, nên các máy không ghi đè lên nhau
  - file thay đổi được giữ 30 ngày
  - **đừng xóa hay sửa tay thư mục này**
- **Hai máy cùng sửa một mục**: lần sửa sau cùng được giữ lại. Nếu cùng một IMEI được nhập ở hai máy, máy kia không ghi đè mà báo ở mục **Cần xem lại** trong màn Sao lưu & đồng bộ. Xóa bản trùng ở một máy rồi bấm **Thử lại**.
- **Máy lâu không đồng bộ** (gần 30 ngày): màn Sao lưu & đồng bộ hiện thẻ đỏ **Máy này lâu chưa đồng bộ**. Chạm vào để gửi nốt thay đổi còn trên máy rồi tải lại dữ liệu shop, vì các thay đổi cũ hơn 30 ngày đã bị xóa khỏi Drive.
- Thông tin cửa hàng (tên, logo, điều khoản) chỉ đi kèm bản sao lưu lúc máy tham gia shop. Đổi sau đó thì phải sửa trên từng máy.
