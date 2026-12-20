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
    from("src/main/java")
    into(layout.buildDirectory.dir("androidSources"))
    filteringCharset = "UTF-8"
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
