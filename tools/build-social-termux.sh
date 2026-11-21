#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail
umask 077
repo=$(cd "$(dirname "$0")/.." && pwd)
cache="${VYPERIA_SDK_CACHE:-$HOME/.cache/vyperia-rpc}"
sdk="$cache/social-sdk"
keys="$HOME/.local/share/vyperia-rpc/signing"
app_id="${DISCORD_APPLICATION_ID:?Set DISCORD_APPLICATION_ID to the registered application ID}"
[[ "$app_id" =~ ^[0-9]{17,20}$ ]] || { echo 'Invalid application ID' >&2; exit 1; }
aar="${DISCORD_SDK_AAR:-$sdk/discord_partner_sdk.aar}"
[[ -s "$aar" && -s "$cache/android.jar" && -s "$cache/r8.jar" ]] || { echo 'Missing official SDK AAR or cached Android build tools' >&2; exit 1; }
[[ -s "$keys/key.p12" && -s "$keys/pass" ]] || { echo 'Build the local edition once to create the signing key' >&2; exit 1; }
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/sdk" "$tmp/gen" "$tmp/classes" "$tmp/dex" "$tmp/lib"
unzip -oq "$aar" -d "$tmp/sdk"
python "$repo/tools/social-deps.py" "$sdk/deps-v2"
src="$repo/app/src/main"
code=$(sed -nE 's/^[[:space:]]*versionCode ([0-9]+).*$/\1/p' "$repo/app/build.gradle")
version=$(sed -nE "s/^[[:space:]]*versionName '([^']+)'.*$/\1/p" "$repo/app/build.gradle")
[[ -n "$code" && -n "$version" ]]

clang++ --target=aarch64-linux-android29 -std=c++20 -O2 -shared -fPIC -fvisibility=hidden -I"$tmp/sdk/prefab/modules/discord_partner_sdk/include" "$src/cpp/social.cpp" -L"$tmp/sdk/jni/arm64-v8a" -ldiscord_partner_sdk -landroid -llog -Wl,-soname,libvyperia_social.so -o "$tmp/lib/libvyperia_social.so"
cp "$tmp/sdk/jni/arm64-v8a/libdiscord_partner_sdk.so" "$tmp/lib/"
cp "$PREFIX/lib/libc++_shared.so" "$tmp/lib/"
python - "$src/AndroidManifest.xml" "$tmp/manifest.xml" "$app_id" "$sdk/deps-v2" <<'PY'
import sys,xml.etree.ElementTree as E,pathlib
ns="http://schemas.android.com/apk/res/android"
E.register_namespace("android",ns)
a=lambda x:"{"+ns+"}"+x
root=E.parse(sys.argv[1]).getroot()
app=root.find("application")
app.set(a("extractNativeLibs"),"true")
queries=root.find("queries")
for action in ("android.support.customtabs.action.CustomTabsService","com.discord.socialsdk.rpc.IDiscordRpcService"):
    i=E.SubElement(queries,"intent");E.SubElement(i,"action",{a("name"):action})
E.SubElement(app,"meta-data",{a("name"):"socialApplicationId",a("value"):"discord-"+sys.argv[3]})
act=E.SubElement(app,"activity",{a("name"):"com.discord.socialsdk.AuthenticationActivity",a("exported"):"true",a("theme"):"@android:style/Theme.Translucent.NoTitleBar",a("launchMode"):"singleTask"})
i=E.SubElement(act,"intent-filter")
E.SubElement(i,"action",{a("name"):"android.intent.action.VIEW"})
for cat in ("DEFAULT","BROWSABLE"):E.SubElement(i,"category",{a("name"):"android.intent.category."+cat})
E.SubElement(i,"data",{a("scheme"):"discord-"+sys.argv[3]})
# Include AndroidX application declarations where present.
for p in pathlib.Path(sys.argv[4]).glob("*/AndroidManifest.xml"):
    lib=E.parse(p).getroot()
    libapp=lib.find("application")
    if libapp is not None:
        for child in libapp:
            # Profile installation is optional in this non-Gradle build; avoid adding its startup receiver/provider.
            if child.tag in ("provider","receiver") and ("startup" in child.get(a("name"),"") or "profileinstaller" in child.get(a("name"),"")):continue
            app.append(child)
for node in root.iter():
    for k,v in list(node.attrib.items()):node.set(k,v.replace("${applicationId}",root.get("package")))
E.ElementTree(root).write(sys.argv[2],encoding="utf-8",xml_declaration=True)
PY
res=()
packages=()
for d in "$sdk/deps-v2"/*/; do
  if [[ -d "$d/res" ]]; then
    name=$(basename "$d")
    aapt2 compile --dir "$d/res" -o "$tmp/$name.zip"
    res+=(-R "$tmp/$name.zip")
    pkg=$(python -c 'import sys,xml.etree.ElementTree as E;print(E.parse(sys.argv[1]).getroot().get("package"))' "$d/AndroidManifest.xml")
    packages+=("$pkg")
  fi
done
aapt2 compile --dir "$src/res" -o "$tmp/appres.zip"
extra=$(IFS=:; echo "${packages[*]}")
args=()
[[ -z "$extra" ]] || args+=(--extra-packages "$extra")
aapt2 link -I "$cache/android.jar" --manifest "$tmp/manifest.xml" -A "$src/assets" --min-sdk-version 29 --target-sdk-version 36 --version-code "$code" --version-name "$version" --auto-add-overlay "${args[@]}" --java "$tmp/gen" -o "$tmp/base.apk" "${res[@]}" -R "$tmp/appres.zip"
mapfile -d '' -t files < <(find "$src/java" "$tmp/gen" -name '*.java' -print0)
mapfile -d '' -t jars < <(find "$tmp/sdk/libs" "$sdk/deps-v2" -name '*.jar' -print0)
cp="$cache/android.jar"
for j in "${jars[@]}"; do cp="$cp:$j"; done
javac --release 17 -encoding UTF-8 -cp "$cp" -d "$tmp/classes" "${files[@]}"
jar cf "$tmp/classes.jar" -C "$tmp/classes" .
java -cp "$cache/r8.jar" com.android.tools.r8.D8 --release --min-api 29 --lib "$cache/android.jar" --output "$tmp/dex" "$tmp/classes.jar" "${jars[@]}"
python - "$tmp/base.apk" "$tmp/dex" "$tmp/lib" <<'PY'
import sys,zipfile,pathlib
with zipfile.ZipFile(sys.argv[1],"a",compression=zipfile.ZIP_DEFLATED) as z:
    for f in pathlib.Path(sys.argv[2]).glob("*.dex"):z.write(f,f.name)
    for f in pathlib.Path(sys.argv[3]).glob("*.so"):z.write(f,"lib/arm64-v8a/"+f.name)
PY
out="${1:-$repo/app/build/outputs/apk/release/Vyperia-RPC-v$version.apk}"
mkdir -p "$(dirname "$out")"
apksigner sign --ks "$keys/key.p12" --ks-pass "file:$keys/pass" --ks-key-alias vyperia --out "$tmp/signed.apk" "$tmp/base.apk"
apksigner verify "$tmp/signed.apk"
cp "$tmp/signed.apk" "$out"
echo "Built $out"
