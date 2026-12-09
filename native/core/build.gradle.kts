plugins { id("org.jetbrains.kotlin.jvm") }
kotlin { jvmToolchain(17) }
sourceSets { test { kotlin.srcDir("src/test/kotlin") } }
// اختبارات النواة: كل ملف اختبار main() مستقل. ./gradlew :core:runTests بيشغّلهم كلهم ويفشل لو أي واحد فشل.
val testMains = listOf("LedgerTestsKt", "SyncDiffTestsKt", "SyncCycleTestsKt", "SnapshotTestsKt", "TxJsonTestsKt", "ItemsTestsKt", "ActionsTestsKt", "AdvisorTestsKt", "EditTxTestsKt")
val testTasks = testMains.map { m ->
    tasks.register<JavaExec>("run$m") {
        classpath = sourceSets["test"].runtimeClasspath; mainClass.set("dev.masroofy.core.$m"); workingDir = projectDir.parentFile; maxHeapSize = "1g" }
}
tasks.register("runTests") { dependsOn(testTasks) }
