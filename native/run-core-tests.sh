#!/bin/sh
# يشغّل اختبارات النواة (حسابات + مزامنة + تفاضلي ضد كود الموقع) بدون Android. يحتاج JDK وملفات Kotlin compiler من Gradle.
L=${GRADLE_LIB:-$(dirname $(dirname $(readlink -f $(command -v gradle))))/lib}
[ -d "$L" ] || L=/opt/gradle-8.14.3/lib
K=$(ls $L/kotlin-stdlib-2*.jar|head -1)
CP=$(ls $L/kotlin-compiler-embeddable-*.jar $L/kotlin-stdlib-2*.jar $L/kotlin-script-runtime-*.jar $L/kotlin-reflect-*.jar $L/kotlin-daemon-embeddable-*.jar $L/trove4j*.jar $L/annotations-*.jar $L/kotlinx-coroutines-core-jvm*.jar | tr '\n' ':')
OUT=${OUT_DIR:-out}
rm -rf $OUT && java -cp "$CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -cp $K -d $OUT core/src/main core/src/test/kotlin || exit 1
cp -r core/src/test/resources/* $OUT/ 
java -cp $OUT:$K dev.masroofy.core.LedgerTestsKt || exit 1
java -Xmx1g -cp $OUT:$K dev.masroofy.core.SyncDiffTestsKt || exit 1
java -Xmx1g -cp $OUT:$K dev.masroofy.core.SyncCycleTestsKt || exit 1
java -cp $OUT:$K dev.masroofy.core.SnapshotTestsKt || exit 1
java -cp $OUT:$K dev.masroofy.core.TxJsonTestsKt || exit 1
java -cp $OUT:$K dev.masroofy.core.ItemsTestsKt || exit 1
java -cp $OUT:$K dev.masroofy.core.ActionsTestsKt || exit 1
java -cp $OUT:$K dev.masroofy.core.AdvisorTestsKt || exit 1
java -cp $OUT:$K dev.masroofy.core.EditTxTestsKt
