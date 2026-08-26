plugins {
    application
}

dependencies {
    implementation(project(":core"))
}

application {
    mainClass.set("org.stellaris.portraitstudio.app.Main")
}

tasks.jar {
    manifest {
        attributes(
            "Main-Class" to "org.stellaris.portraitstudio.app.Main",
            "Implementation-Version" to project.version
        )
    }
}

/** Один jar со всем содержимым — и вход для jpackage, и запасной вариант для тех, у кого есть Java. */
val fatJar = tasks.register<Jar>("fatJar") {
    archiveClassifier.set("all")
    manifest {
        attributes(
            "Main-Class" to "org.stellaris.portraitstudio.app.Main",
            // по нему приложение знает свою версию: в интерфейсе и в выводе --version
            "Implementation-Version" to project.version
        )
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    dependsOn(configurations.runtimeClasspath)       // иначе jar ядра ещё не собран
    from(sourceSets.main.get().output)
    from({ configurations.runtimeClasspath.get().map { if (it.isDirectory) it else zipTree(it) } })
}

val jpackageInput = layout.buildDirectory.dir("jpackage-input")
val distDir = layout.buildDirectory.dir("dist")

val collectForPackaging = tasks.register<Copy>("collectForPackaging") {
    from(fatJar)
    into(jpackageInput)
}

/**
 * Самодостаточный каталог приложения: внутри урезанная JVM, поэтому устанавливать Java не нужно.
 * app-image собирается на любой платформе, в отличие от инсталляторов, которым нужны WiX и подписи.
 */
val appImage = tasks.register<Exec>("appImage") {
    group = "distribution"
    description = "Собирает приложение с собственной JVM в build/dist"
    dependsOn(collectForPackaging)

    val javaHome = System.getProperty("java.home")
    val jarName = "app-${project.version}-all.jar"

    doFirst {
        delete(distDir.get().asFile.resolve("Stellaris Portrait Studio"))
        distDir.get().asFile.mkdirs()
    }

    // macOS отвергает версию пакета, начинающуюся с нуля, а до релиза мы живём на 0.x. Настоящую
    // версию приложение всё равно берёт из манифеста jar и показывает её в интерфейсе и в --version.
    val packageVersion = if (osTag() == "macos") {
        project.version.toString().replaceFirst(Regex("^0\\."), "1.")
    } else {
        project.version.toString()
    }

    val arguments = mutableListOf(
        "$javaHome/bin/jpackage",
        "--type", "app-image",
        "--name", "Stellaris Portrait Studio",
        "--app-version", packageVersion,
        "--vendor", "faint",
        "--input", jpackageInput.get().asFile.absolutePath,
        "--main-jar", jarName,
        "--main-class", "org.stellaris.portraitstudio.app.Main",
        "--dest", distDir.get().asFile.absolutePath,
        "--java-options", "-Dfile.encoding=UTF-8",
        // http-сервер и работа с изображениями: без них образ не запустится
        "--add-modules", "java.base,java.desktop,java.logging,jdk.httpserver"
    )
    // каждая система принимает только свой формат иконки, и macOS-варианта у нас пока нет
    val icon = file("icons/app." + when (osTag()) {
        "windows" -> "ico"
        "macos" -> "icns"
        else -> "png"
    })
    if (icon.isFile) {
        arguments += listOf("--icon", icon.absolutePath)
    }
    // приложение печатает адрес и живёт, пока открыто окно; без консоли его нечем ни прочитать,
    // ни закрыть, а командный режим замолкает совсем
    if (osTag() == "windows") {
        arguments += "--win-console"
    }
    commandLine(arguments)
}

// имя distZip занято плагином application
tasks.register<Zip>("releaseZip") {
    group = "distribution"
    description = "Упаковывает готовое приложение в архив для релиза"
    dependsOn(appImage)
    archiveFileName.set("stellaris-portrait-studio-${project.version}-${osTag()}.zip")
    destinationDirectory.set(layout.buildDirectory.dir("release"))
    from(distDir)
}

fun osTag(): String {
    val os = System.getProperty("os.name").lowercase()
    return when {
        os.contains("win") -> "windows"
        os.contains("mac") -> "macos"
        else -> "linux"
    }
}

/**
 * Стенд: тот же интерфейс, что у пользователя, но из текущего кода — им проверяют правку живьём.
 * Порт не назначаем: система даёт свободный, поэтому второй стенд не спорит с первым за 8800,
 * а адрес с одноразовым токеном приложение печатает само и само же открывает браузер.
 * Памяти просим с запасом: нейросеть держит модель и буферы на сотни мегабайт.
 */
tasks.register<JavaExec>("stand") {
    group = "application"
    description = "Поднимает стенд с интерфейсом в браузере"
    mainClass.set("org.stellaris.portraitstudio.app.Main")
    classpath = sourceSets.main.get().runtimeClasspath
    jvmArgs = listOf("-Xmx4g", "-Dfile.encoding=UTF-8")
    args = listOf("serve")
    standardInput = System.`in`
}
