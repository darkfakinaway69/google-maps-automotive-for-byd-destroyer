extension {
    name = "extensions/extension.mpe"
}

android {
    namespace = "app.mapsvoice.extension"
    // For MapsCar: only to compile against, cars bring it themselves.
    useLibrary("android.car")
}
