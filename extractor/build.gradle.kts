plugins {
    `java-library`
    alias(libs.plugins.protobuf)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 17
}

// The Charset overloads of java.net's form codec are absent on Android 8/9.
// Adapt only the Java compile inputs, keeping the pinned vendor files byte-identical.
val androidSources by tasks.registering(Sync::class) {
    inputs.file("build.gradle.kts")
    from("src/main/java")
    into(layout.buildDirectory.dir("androidSources"))
    filteringCharset = "UTF-8"
    // Freeofy only consumes the player response. Keep the full upstream path
    // available, but let downloads opt out of the web metadata and "next" calls.
    filesMatching("**/youtube/extractors/YoutubeStreamExtractor.java") {
        filter { line: String ->
            when (line.trim()) {
                "private JsonObject playerResponse;" -> """
                    $line
                    private boolean playerOnly;
                    public void usePlayerOnly() { playerOnly = true; }
                """.trimIndent()
                "setStreamType();" -> """
                    $line
                    if (playerOnly) {
                        nextResponse = new JsonObject();
                        playerMicroFormatRenderer = new JsonObject();
                        thumbnailsArray = playerResponse.getObject(VIDEO_DETAILS)
                                .getObject(THUMBNAIL).getArray(THUMBNAILS);
                        return;
                    }
                """.trimIndent()
                else -> line
            }
        }
    }
    filesMatching("**/extractor/utils/Utils.java") {
        filter { line: String ->
            when {
                "return URLEncoder.encode(" in line || "return URLDecoder.decode(" in line ->
                    "        try { " + line.trim().replace("StandardCharsets.UTF_8", "StandardCharsets.UTF_8.name()") +
                        " } catch (java.io.UnsupportedEncodingException impossible) { throw new AssertionError(impossible); }"
                else -> line
            }
        }
    }
}
sourceSets.main { java.setSrcDirs(listOf(androidSources, tasks.named("generateProto"))) }

dependencies {
    implementation(libs.jsoup)
    implementation(libs.jsr305)
    implementation(libs.protobuf)
    implementation(libs.rhino)
    implementation(libs.engine)
}
protobuf {
    protoc { artifact = "com.google.protobuf:protoc:${libs.versions.protobuf.get()}" }
    generateProtoTasks {
        all().forEach { it.builtins { named("java") { option("lite") } } }
    }
}
tasks.jar { exclude("**/*.proto") }
