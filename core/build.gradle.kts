plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(11)
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.gson)
}

val groundTruthDataDir = providers.gradleProperty("groundTruthDir")
    .map { rootProject.layout.projectDirectory.dir(it) }
    .orElse(rootProject.layout.projectDirectory.dir("data"))

tasks.register<JavaExec>("groundTruthScore") {
    group = "verification"
    description = "Score circadian algorithms against companion ground-truth fixtures in /data."
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("one.aozora.darkhour.core.circadian.groundtruth.GroundTruthScoringRunner")

    args(
        "--data-dir=${groundTruthDataDir.get().asFile.absolutePath}",
        "--algorithms=${providers.gradleProperty("scoreAlgorithms").getOrElse("all")}",
    )
}

tasks.register<JavaExec>("groundTruthTune") {
    group = "verification"
    description = "Search circadian parameters; use -PtuneUpdateResource=true to update tuned defaults."
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("one.aozora.darkhour.core.circadian.groundtruth.GroundTruthTuner")

    args(
        "--data-dir=${groundTruthDataDir.get().asFile.absolutePath}",
        "--algorithms=${providers.gradleProperty("tuneAlgorithms").getOrElse("csf-v1")}",
        "--samples=${providers.gradleProperty("tuneSamples").getOrElse("256")}",
        "--generations=${providers.gradleProperty("tuneGenerations").getOrElse("8")}",
        "--population=${providers.gradleProperty("tunePopulation").getOrElse("32")}",
        "--threads=${providers.gradleProperty("tuneThreads").getOrElse("2")}",
        "--seed=${providers.gradleProperty("tuneSeed").getOrElse("25072026")}",
        "--window-days=${providers.gradleProperty("tuneWindowDays").getOrElse("42")}",
        "--parameters=${providers.gradleProperty("tuneParameters").getOrElse("")}",
        "--output=${layout.buildDirectory.dir("reports/ground-truth-tuning").get().asFile.absolutePath}",
    )

    val updateResource = providers.gradleProperty("tuneUpdateResource").getOrElse("false")
    require(updateResource == "true" || updateResource == "false") {
        "tuneUpdateResource must be 'true' or 'false'"
    }
    if (updateResource.toBoolean()) {
        args(
            "--update-resource=${layout.projectDirectory.file(
                "src/main/resources/one/aozora/darkhour/core/circadian/circadian-algorithm-parameters.tsv",
            ).asFile.absolutePath}",
        )
    }
}

tasks.register<JavaExec>("groundTruthCausal") {
    group = "verification"
    description = "Compare blocked causal circadian forecasts against companion ground-truth fixtures in /data."
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("one.aozora.darkhour.core.circadian.groundtruth.GroundTruthCausalRunner")

    args(
        "--data-dir=${groundTruthDataDir.get().asFile.absolutePath}",
        "--algorithms=${providers.gradleProperty("causalAlgorithms").getOrElse("all")}",
        "--history-days=${providers.gradleProperty("causalHistoryDays").getOrElse("180")}",
        "--horizon-days=${providers.gradleProperty("causalHorizonDays").getOrElse("42")}",
        "--spacing-days=${providers.gradleProperty("causalSpacingDays").getOrElse("42")}",
        "--overrides=${providers.gradleProperty("causalOverrides").getOrElse("")}",
        "--output=${layout.buildDirectory.dir("reports/ground-truth-causal").get().asFile.absolutePath}",
    )
}

tasks.register<JavaExec>("exportCircadianPredictions") {
    group = "verification"
    description = "Run registered circadian algorithms on a Health Connect sleep JSON export and emit predictions JSON for visual review."
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("one.aozora.darkhour.core.circadian.groundtruth.CircadianPredictionExporter")

    val exportInput = providers.gradleProperty("exportInput")
        .map { value ->
            val trimmed = value.trim()
            if (trimmed.isEmpty()) "" else rootProject.file(trimmed).absolutePath
        }
        .orElse("")
    val exportOutput = providers.gradleProperty("exportOutput")
        .map { value -> rootProject.file(value.trim()).absolutePath }
        .orElse(layout.buildDirectory.dir("reports/circadian-predictions").map { it.asFile.absolutePath })
    args(
        "--input=${exportInput.get()}",
        "--algorithms=${providers.gradleProperty("exportAlgorithms").getOrElse("all")}",
        "--extra-days=${providers.gradleProperty("exportExtraDays").getOrElse("0")}",
        "--output=${exportOutput.get()}",
    )
}
