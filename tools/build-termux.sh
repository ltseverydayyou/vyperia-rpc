#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail
umask 077
repo=$(cd "$(dirname "$0")/.." && pwd)
cache="${VYPERIA_SDK_CACHE:-$HOME/.cache/vyperia-rpc}"
keys="$HOME/.local/share/vyperia-rpc/signing"
mkdir -p "$cache" "$keys"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
if [[ ! -s "$cache/android.jar" ]]; then
  if [[ -s "$HOME/.cache/vyperia-optimizer/android.jar" ]]; then cp "$HOME/.cache/vyperia-optimizer/android.jar" "$cache/android.jar"; else curl -fsSL https://dl.google.com/android/repository/platform-36_r02.zip -o "$tmp/platform.zip"; unzip -jo "$tmp/platform.zip" '*/android.jar' -d "$cache"; fi
fi
if [[ ! -s "$cache/r8.jar" ]]; then
  if [[ -s "$HOME/.cache/vyperia-optimizer/r8.jar" ]]; then cp "$HOME/.cache/vyperia-optimizer/r8.jar" "$cache/r8.jar"; else curl -fsSL https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.13.19/r8-8.13.19.jar -o "$cache/r8.jar"; fi
fi
src="$repo/app/src/main"
code=$(sed -nE 's/^[[:space:]]*versionCode ([0-9]+).*$/\1/p' "$repo/app/build.gradle")
version=$(sed -nE "s/^[[:space:]]*versionName '([^']+)'.*$/\1/p" "$repo/app/build.gradle")
[[ -n "$code" && -n "$version" ]]

mkdir -p "$tmp/gen" "$tmp/classes" "$tmp/dex"
aapt2 compile --dir "$src/res" -o "$tmp/res.zip"
aapt2 link -I "$cache/android.jar" --manifest "$src/AndroidManifest.xml" -A "$src/assets" --min-sdk-version 29 --target-sdk-version 36 --version-code "$code" --version-name "$version" --java "$tmp/gen" -o "$tmp/base.apk" "$tmp/res.zip"
mapfile -d '' -t files < <(find "$src/java" "$tmp/gen" -name '*.java' -print0)
javac --release 17 -encoding UTF-8 -cp "$cache/android.jar" -d "$tmp/classes" "${files[@]}"
jar cf "$tmp/classes.jar" -C "$tmp/classes" .
java -cp "$cache/r8.jar" com.android.tools.r8.D8 --release --min-api 29 --lib "$cache/android.jar" --output "$tmp/dex" "$tmp/classes.jar"
python - "$tmp/base.apk" "$tmp/dex" <<'PY'
import sys,zipfile,pathlib
with zipfile.ZipFile(sys.argv[1],'a',compression=zipfile.ZIP_DEFLATED) as z:
 for f in pathlib.Path(sys.argv[2]).glob('*.dex'):z.write(f,f.name)
PY
if [[ ! -f "$keys/key.p12" ]]; then
 python -c 'import secrets;print(secrets.token_hex(24))' > "$keys/pass"
 keytool -genkeypair -alias vyperia -keyalg RSA -keysize 3072 -validity 10000 -keystore "$keys/key.p12" -storetype PKCS12 -storepass:file "$keys/pass" -dname 'CN=Vyperia RPC'
fi
out="${1:-$repo/app/build/outputs/apk/release/Vyperia-RPC.apk}"
mkdir -p "$(dirname "$out")"
apksigner sign --ks "$keys/key.p12" --ks-pass "file:$keys/pass" --ks-key-alias vyperia --out "$tmp/signed.apk" "$tmp/base.apk"
apksigner verify "$tmp/signed.apk"
cp "$tmp/signed.apk" "$out"
echo "Built $out"
