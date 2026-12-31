// The game's logic is plain Kotlin, compiled with the compiler inside the Gradle distribution, so it
// builds and tests with no network and no downloaded library.
plugins { base }

val gradleLib = gradle.gradleHomeDir!!.resolve("lib")
val kotlinCompiler = fileTree(gradleLib) {
    include("kotlin-*.jar", "kotlinx-coroutines-core-jvm-*.jar", "annotations-*.jar")
}
val stdlib = fileTree(gradleLib) { include("kotlin-stdlib-2*.jar") }
val coreOut = layout.buildDirectory.dir("classes/core")
val testOut = layout.buildDirectory.dir("classes/coreTest")

/** [friend] is code whose internal parts may be used: the tests may use the core's. */
fun kotlinCompile(name: String, src: String, out: Provider<Directory>, cp: FileCollection, friend: Provider<Directory>? = null) =
    tasks.register<JavaExec>(name) {
        inputs.dir(src)
        inputs.files(cp)
        outputs.dir(out)
        // What is no longer in the source must not live on in the output.
        val old = out.get().asFile
        doFirst { old.deleteRecursively() }
        classpath = kotlinCompiler
        mainClass = "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler"
        jvmArgs("--enable-native-access=ALL-UNNAMED")
        // Newer JDKs warn without this; older ones will not start with it.
        if (JavaVersion.current() >= JavaVersion.VERSION_23) jvmArgs("--sun-misc-unsafe-memory-access=allow")
        args(
            "-no-stdlib", "-no-reflect", "-jvm-target", "17", "-Werror",
            "-cp", cp.asPath, "-d", out.get().asFile.path, file(src).path,
        )
        if (friend != null) args("-Xfriend-paths=" + friend.get().asFile.path)
    }

val compileCore = kotlinCompile("compileCore", "core/src/main/kotlin", coreOut, stdlib)
val compileCoreTest = kotlinCompile("compileCoreTest", "core/src/test/kotlin", testOut, files(coreOut) + stdlib, friend = coreOut)
compileCoreTest { dependsOn(compileCore) }

val test = tasks.register<JavaExec>("test") {
    group = "verification"
    description = "Runs every core test."
    dependsOn(compileCoreTest)
    classpath = files(coreOut, testOut) + stdlib
    mainClass = "feetonfire.test.MainKt"
    providers.gradleProperty("only").orNull?.let { args(it) }
}

tasks.named("check") { dependsOn(test) }
