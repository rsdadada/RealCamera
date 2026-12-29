
val irisApi = sourceSets.create("irisApi")
dependencies {
    compileOnly(irisApi.output)
}
