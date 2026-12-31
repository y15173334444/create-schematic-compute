#!/bin/bash
# 单独构建编辑器，不改模组的 sourceSets。 / Build the editor separately from the mod.
set -euo pipefail
cd "$(dirname "$0")/../.."
root="$(pwd -P)"
tool=tools/starry-night-editor
out=build/starry-night-editor
name="StarryNight Editor v34"
app="$out/$name.app"
action=${1:-package}
pkg=io.github.y15173334444.create_schematic_compute.client.editor
src=src/main/java/${pkg//.//}
sources=("$tool"/src/*.java "$src"/StarryNight{Sampler,Controls,Rig,Stance}.java "$src"/Tutorial{DragonModel,Gaze,Speech}.java)
case "$action" in
    compile|package|test) ;;
    open)
        # 复制工作树后不能往旧项目保存姿势。 / Never save into the old project after copying a checkout.
        if [[ -x "$app/Contents/MacOS/$name" ]] &&
           grep -Fqx "java-options=-Dstarrynight.project=$root" "$app/Contents/app/$name.cfg"; then
            # 姿势从磁盘载入，代码和烘焙资源变化才需重打包。
            # Poses are live files. Only refresh bundled code and baked resources.
            stale=false
            for file in "${sources[@]}" "$tool"/AppIcon.java "$tool"/editor.sh \
                    assets-src/starry_night/{LICENSE,starry_night.bbmodel,starry_night.png} \
                    gradle/tutorial-dragon.gradle build/generated/tutorial/starry_night.bin; do
                if [[ "$file" -nt "$app/Contents/app/editor.jar" ]]; then stale=true; break; fi
            done
            if [[ "$stale" == false ]]; then exec open "$app"; fi
        fi
        ;;
    *) echo "Usage: $0 [compile|package|open|test [--window]]" >&2; exit 2 ;;
esac

fail() { echo "$*" >&2; exit 1; }

# 独立工作树可复用主仓的 JDK。 / Linked worktrees may reuse the main checkout's JDK.
common="$(git rev-parse --git-common-dir 2>/dev/null || echo .git)"
jdk=
for dir in "${JDK21_HOME:-}" "${JAVA_HOME:-}" "$root/.gradle/csc-client/jdk/Contents/Home" \
           "$(dirname "$common")/.gradle/csc-client/jdk/Contents/Home" \
           "$(/usr/libexec/java_home -v 21 2>/dev/null || true)"; do
    if [[ -x "$dir/bin/javac" && -f "$dir/release" ]] && grep -q '^JAVA_VERSION="21[."]' "$dir/release"; then
        jdk="$(cd "$dir" && pwd -P)"
        break
    fi
done
[[ -n "$jdk" ]] || fail '请用 JDK21_HOME 指定 JDK 21。 / Set JDK21_HOME to a JDK 21 installation.'
export JAVA_HOME="$jdk" PATH="$jdk/bin:$PATH"

game=build/classes/java/main
art=assets-src/starry_night
sn1=build/generated/tutorial/starry_night.bin
for asset in starry_night.bbmodel starry_night.png LICENSE; do
    [[ -s "$art/$asset" ]] || fail "缺少美术源文件 / Missing art source: $art/$asset"
done

# 首次构建或原稿更新时才调用现有任务。 / Reuse existing tasks on a cold checkout or after art changes.
gradle_home="${GRADLE_USER_HOME:-$HOME/.gradle}"
tasks=()
if [[ ! -s "$sn1" || "$art/starry_night.bbmodel" -nt "$sn1" ||
      "$art/starry_night.png" -nt "$sn1" || gradle/tutorial-dragon.gradle -nt "$sn1" ]]; then
    tasks+=(exportTutorialDragon)
fi
# 追视目标的 Pt、Box 只用于编译游戏内方法签名。 / Pt and Box are compile-only types for in-game gaze input.
if [[ ! -f "$game/${pkg//.//}/WireGeometry\$Pt.class" || ! -f "$game/${pkg//.//}/TutorialUi\$Box.class" ]]; then
    tasks+=(compileJava)
fi
if (( ${#tasks[@]} )); then
    # wrapper 本身不受 --offline 约束，直接使用已缓存的同版本发行包。
    # Launch the cached distribution directly. The wrapper can download Gradle even with --offline.
    dist="$(sed -n 's#^distributionUrl=.*/\(.*\)\.zip$#\1#p' gradle/wrapper/gradle-wrapper.properties)"
    gradle=("$gradle_home/wrapper/dists/$dist"/*/*/bin/gradle)
    [[ -x "${gradle[0]}" ]] || fail "缺少离线 Gradle 发行包 / Missing local Gradle distribution: $dist"
    "${gradle[0]}" --offline --no-daemon "${tasks[@]}"
fi

# 仅使用本地缓存，亦可显式指定两个 jar。 / Use local caches or explicit paths to the two libraries.
cache="$gradle_home/caches"
library() {
    local group=$1 module=$2 version=$3 path
    for path in "$cache/modules-2/files-2.1/$group/$module/$version"/*/"$module-$version.jar" \
                "$cache/minecraft/libraries/${group//.//}/$module/$version/$module-$version.jar"; do
        if [[ -f "$path" ]]; then echo "$path"; return; fi
    done
    fail "缺少本地依赖 / Missing cached library: $module-$version.jar (JOML_JAR, GSON_JAR)"
}
joml="${JOML_JAR:-$(library org.joml joml 1.10.5)}"
gson="${GSON_JAR:-$(library com.google.code.gson gson 2.10.1)}"
mkdir -p "$out"
stage="$(mktemp -d "$out/.editor.XXXXXXXX")"
trap 'rm -rf "$stage"' EXIT
mkdir "$stage/classes" "$stage/lib"
cp "$joml" "$gson" "$stage/lib/"
javac --release 21 -encoding UTF-8 -proc:none -sourcepath '' -cp "$stage/lib/*:$game" \
    -d "$stage/classes" "${sources[@]}"
cp "$sn1" "$art/starry_night.png" "$stage/classes/"
rm -rf "$out/classes" "$out/lib"
mv "$stage/classes" "$stage/lib" "$out/"
if [[ "$action" == test ]]; then
    shift
    classpath="$out/classes:$out/lib/*"
    javac --release 21 -encoding UTF-8 -proc:none -cp "$classpath" -d "$stage/test" "$tool"/test/*.java
    java -ea -cp "$stage/test:$classpath" "$pkg.PoseLibraryTest"
    java -ea -cp "$stage/test:$classpath" "$pkg.MotionLibraryTest"
    java -ea -cp "$stage/test:$classpath" "$pkg.BlendTest"
    java -ea -cp "$stage/test:$classpath" "$pkg.EditorTest" "$@"
    java -ea -cp "$stage/test:$classpath" "$pkg.TimelineTest" "$@"
    java -ea -cp "$stage/test:$classpath" "$pkg.FaceMapperTest"
    java -ea -cp "$stage/test:$classpath" "$pkg.LivePresetsTest"
    java -ea -cp "$stage/test:$classpath" "$pkg.LiveProjectionTest"
    exit
fi
if [[ "$action" == compile ]]; then
    echo "$out/classes:$out/lib/*"
    exit
fi

# 只打包所需的类、SN1 和贴图。姿势和原稿留在项目中。
# Package just the classes, SN1 and texture. Editable poses and art stay in the project.
[[ -f "$out/classes/${pkg//.//}/StarryNightEditor.class" ]] || fail '缺少入口 / Missing StarryNightEditor'
mkdir "$stage/input" "$stage/App.iconset"
cp "$out"/lib/*.jar LICENSE "$stage/input/"
cp "$art/LICENSE" "$stage/input/LICENSE-StarryNight.txt"
jar --create --file "$stage/input/editor.jar" -C "$out/classes" .
java -Djava.awt.headless=true "$tool/AppIcon.java" "$stage/App.iconset"
iconutil -c icns -o "$stage/App.icns" "$stage/App.iconset"
jpackage --type app-image --dest "$stage" --name "$name" --app-version 34.0 --icon "$stage/App.icns" \
    --input "$stage/input" --main-jar editor.jar --main-class "$pkg.StarryNightEditor" \
    --add-modules java.desktop,jdk.unsupported --java-options "\"-Dstarrynight.project=$root\""
rm -rf "$app"
mv "$stage/$name.app" "$app"
echo "$root/$app"
if [[ "$action" == open ]]; then open "$app"; fi
