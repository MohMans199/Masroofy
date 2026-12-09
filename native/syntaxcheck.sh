#!/bin/sh
# فحص صياغة Kotlin لكود Android بدون مكتبات Android: أخطاء الصياغة بتظهر، وأخطاء "Unresolved reference" متوقعة وبتتجاهل.
cd "$(dirname "$0")"
L=${GRADLE_LIB:-/opt/gradle-8.14.3/lib}
CP=$(ls $L/kotlin-compiler-embeddable-*.jar $L/kotlin-stdlib-2*.jar $L/kotlin-script-runtime-*.jar $L/kotlin-reflect-*.jar $L/kotlin-daemon-embeddable-*.jar $L/trove4j*.jar $L/annotations-*.jar $L/kotlinx-coroutines-core-jvm*.jar | tr '\n' ':')
java -cp "$CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -cp $(ls $L/kotlin-stdlib-2*.jar|head -1):out -d /tmp/synout app/src/main/kotlin 2>&1 | grep -E "^.*error:" | grep -viE "unresolved reference|cannot infer|Unresolved|type mismatch|overload resolution|none of the following|unresolved" 
