Run from the repository root with JDK 17 or newer:

```sh
out=$(mktemp -d)
src=app/src/main/java/app/leaf/editor
javac -d "$out" "$src/SourceStorage.java" "$src/ProjectArchive.java" docs/host-tests/HostSmoke.java
java -cp "$out" app.leaf.editor.HostSmoke
rm -rf "$out"
```

21 checks passed on a Linux JVM using the source from commit `8245b1e`. These are host-side checks, not Android instrumentation or physical phone verification. They are kept outside the app source and do not trigger a new APK build.
