import pathlib, sys, urllib.request, zipfile, concurrent.futures

deps = """androidx.browser:browser:1.8.0:aar
androidx.annotation:annotation-jvm:1.6.0:jar
androidx.annotation:annotation-experimental:1.4.0:aar
androidx.collection:collection:1.1.0:jar
androidx.concurrent:concurrent-futures:1.1.0:jar
androidx.core:core:1.13.1:aar
androidx.interpolator:interpolator:1.0.0:aar
androidx.lifecycle:lifecycle-runtime:2.6.2:aar
androidx.lifecycle:lifecycle-common:2.6.2:jar
androidx.arch.core:core-common:2.2.0:jar
androidx.arch.core:core-runtime:2.2.0:aar
androidx.profileinstaller:profileinstaller:1.3.0:aar
androidx.startup:startup-runtime:1.1.1:aar
androidx.tracing:tracing:1.0.0:aar
androidx.versionedparcelable:versionedparcelable:1.1.1:aar
com.google.guava:listenablefuture:1.0:jar
org.jetbrains.kotlin:kotlin-stdlib:1.8.22:jar
org.jetbrains.kotlin:kotlin-stdlib-jdk7:1.8.22:jar
org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.8.22:jar
org.jetbrains.kotlinx:kotlinx-coroutines-android:1.6.4:jar
org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.6.4:jar
org.jetbrains.kotlin:kotlin-stdlib-common:1.8.22:jar
org.jetbrains:annotations:13.0:jar""".splitlines()
root = pathlib.Path(sys.argv[1])
root.mkdir(parents=True, exist_ok=True)

def get(dep):
    g,a,v,t = dep.split(":")
    filename=f"{a}-{v}.{t}"
    dest=root/filename
    base = "https://dl.google.com/dl/android/maven2/" if g.startswith("androidx.") else "https://repo.maven.apache.org/maven2/"
    if not dest.is_file():
        req=urllib.request.Request(f"{base}{g.replace('.', '/')}/{a}/{v}/{filename}",headers={"User-Agent":"VyperiaRPC-build/1.0"})
        data=urllib.request.urlopen(req,timeout=25).read()
        tmp=dest.with_suffix(".tmp")
        tmp.write_bytes(data)
        with zipfile.ZipFile(tmp) as z:
            assert z.namelist()
        tmp.replace(dest)
    if t=="aar":
        out=root/(a+"-"+v)
        out.mkdir(exist_ok=True)
        with zipfile.ZipFile(dest) as z:
            for name in z.namelist():
                if name=="classes.jar" or name=="AndroidManifest.xml" or name=="R.txt" or name.startswith(("res/","libs/","assets/")):
                    z.extract(name,out)
    print(filename,flush=True)

with concurrent.futures.ThreadPoolExecutor(max_workers=5) as pool:
    list(pool.map(get,deps))
