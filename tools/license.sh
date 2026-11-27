#!/bin/sh
# PornPhone Pro license codes, signed offline (see app/.../license/License.kt and RELEASE_HANDOFF.md).
#   tools/license.sh init                       create the signing key once, print the public key for the app
#   tools/license.sh issue <email> <yyyy-MM-dd>  print a code for the shop's Google Drive email, valid through that day
set -eu
KEY="${PORNPHONE_LICENSE_KEY:-$HOME/keys/pornphone-license.pem}"

b64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }

case "${1:-}" in
init)
    if [ -e "$KEY" ]; then echo "Đã có khóa: $KEY (không tạo lại; mã cũ sẽ hỏng nếu đổi khóa)" >&2; exit 1; fi
    umask 077
    openssl ecparam -name prime256v1 -genkey -noout -out "$KEY"
    echo "Khóa bí mật: $KEY (giữ cùng keystore, không đưa vào repo)" >&2
    echo "Khóa công khai cho License.kt:" >&2
    openssl ec -in "$KEY" -pubout -outform DER 2>/dev/null | openssl base64 -A
    echo
    ;;
issue)
    email=$(printf '%s' "${2:?email}" | tr '[:upper:]' '[:lower:]' | tr -d ' ')
    expires="${3:?yyyy-MM-dd}"
    case "$expires" in [0-9][0-9][0-9][0-9]-[0-1][0-9]-[0-3][0-9]) ;; *) echo "Ngày phải dạng yyyy-MM-dd" >&2; exit 1 ;; esac
    case "$email" in *@*.*) ;; *) echo "Email không hợp lệ" >&2; exit 1 ;; esac
    payload="1|$email|$expires"
    sig=$(printf '%s' "$payload" | openssl dgst -sha256 -sign "$KEY" | b64url)
    echo "PP1-$(printf '%s' "$payload" | b64url).$sig"
    ;;
*)
    sed -n '2,4p' "$0" >&2; exit 1 ;;
esac
