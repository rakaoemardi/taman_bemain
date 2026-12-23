#!/usr/bin/env bash
# Jalankan sekali dari Codespaces atau komputer tepercaya dengan gh, keytool, openssl.
set -euo pipefail
umask 077
REPO="rakaoemardi/taman_bemain"
KEY_DIR="${HOME}/.local/share/taman-bermain-signing"
KEY_FILE="$KEY_DIR/taman-release.p12"
PASS_FILE="$KEY_DIR/password.txt"

for tool in gh keytool openssl base64; do
  command -v "$tool" >/dev/null || { echo "Alat belum tersedia: $tool" >&2; exit 1; }
done
gh auth status >/dev/null 2>&1 || {
  echo "Login GitHub CLI terlebih dahulu: gh auth login" >&2; exit 1;
}
# Jangan pernah mengganti kunci yang telah disimpan di GitHub.
SECRET_NAMES="$(gh secret list --repo "$REPO" --app actions --json name --jq '.[].name')"
KEY_EXISTS=0
PASS_EXISTS=0
grep -Fxq TAMAN_SIGNING_KEY_B64 <<< "$SECRET_NAMES" && KEY_EXISTS=1
grep -Fxq TAMAN_SIGNING_PASSWORD <<< "$SECRET_NAMES" && PASS_EXISTS=1
if [[ "$KEY_EXISTS" == 1 && "$PASS_EXISTS" == 1 ]]; then
  echo "Kunci permanen sudah terpasang. Kunci tidak diubah."
  echo "Jika perlu build baru, jalankan: gh workflow run android.yml --repo $REPO --ref main"
  exit 0
fi
if [[ "$KEY_EXISTS" != "$PASS_EXISTS" ]]; then
  echo "Hanya satu secret tersedia. Hentikan agar kunci lama tidak tertimpa." >&2
  echo "Gunakan cadangan kunci dan password yang asli untuk melengkapi secret yang hilang." >&2
  exit 1
fi
mkdir -p "$KEY_DIR"
chmod 700 "$KEY_DIR"
if [[ -e "$KEY_FILE" || -e "$PASS_FILE" ]]; then
  [[ -s "$KEY_FILE" && -s "$PASS_FILE" ]] || {
    echo "Cadangan kunci tidak lengkap; tidak membuat kunci baru." >&2; exit 1;
  }
  echo "Menggunakan kembali kunci lokal yang sudah ada."
else
  openssl rand -hex 32 > "$PASS_FILE"
  keytool -genkeypair -storetype PKCS12 -keystore "$KEY_FILE" \
    -storepass:file "$PASS_FILE" -alias taman-release -keyalg RSA -keysize 3072 \
    -validity 10000 -dname "CN=Taman Bermain"
fi
keytool -list -keystore "$KEY_FILE" -storepass:file "$PASS_FILE" -alias taman-release >/dev/null
# Nilai rahasia dikirim lewat stdin, tidak tercetak pada layar atau masuk riwayat shell.
base64 -w0 "$KEY_FILE" | gh secret set TAMAN_SIGNING_KEY_B64 --repo "$REPO" --app actions
gh secret set TAMAN_SIGNING_PASSWORD --repo "$REPO" --app actions < "$PASS_FILE"
echo "Tanda tangan permanen berhasil dikonfigurasi."
echo "Simpan kedua file berikut di tempat privat dan aman (jangan commit):"
echo "$KEY_FILE"
echo "$PASS_FILE"
# Jalankan build setelah kedua secret tersedia.
gh workflow run android.yml --repo "$REPO" --ref main
echo "Lihat hasil: https://github.com/$REPO/actions/workflows/android.yml"
