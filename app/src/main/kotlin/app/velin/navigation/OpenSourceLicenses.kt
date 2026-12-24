package app.velin.navigation

import androidx.annotation.RawRes
import app.velin.R

internal enum class License(val title: String, val shortName: String, @param:RawRes val text: Int) {
    Apache2("Apache License 2.0", "Apache 2.0", R.raw.license_apache_2_0),
    Gpl3("GNU General Public License 3.0", "GPL 3.0", R.raw.license_gpl_3_0),
    Mit("MIT License", "MIT", R.raw.license_mit),
    Mpl2("Mozilla Public License 2.0", "MPL 2.0", R.raw.license_mpl_2_0),
    Bsd3("BSD 3-Clause License", "BSD 3-Clause", R.raw.license_bsd_3_clause),
    Bsd2("BSD 2-Clause License", "BSD 2-Clause", R.raw.license_bsd_2_clause),
    BlueOak("Blue Oak Model License 1.0.0", "Blue Oak 1.0.0", R.raw.license_blue_oak_1_0_0),
    Unicode3("Unicode License v3", "Unicode 3.0", R.raw.license_unicode_3_0),
    Ofl("SIL Open Font License 1.1", "OFL 1.1", R.raw.license_ofl_1_1),
    PublicDomain("Public domain", "public domain", R.raw.license_public_domain),
}

/** One entry of the licenses screen. A family of many [parts], such as Rust crates, has no [version]. */
internal class Component(val name: String, val version: String?, val license: License, val parts: List<String> = emptyList())

@RawRes internal val AppLicenseText = R.raw.license_velin

private val rustCratesApache = listOf(
    "aes 0.8.4", "android_liblog-sys 0.1.4", "android_log 0.1.3", "anyhow 1.0.98", "argon2 0.5.3", "arrayvec 0.7.6",
    "async-trait 0.1.88", "base64 0.22.1", "base64ct 1.7.3", "blake2 0.10.6", "blake3 1.8.2", "block-buffer 0.10.4",
    "block-padding 0.3.3", "bumpalo 3.17.0", "camino 1.1.10", "cbc 0.1.2", "cfg-if 1.0.0", "cipher 0.4.4",
    "const-hex 1.14.1", "const-oid 0.9.6", "constant_time_eq 0.3.1", "cpufeatures 0.2.17", "crypto-common 0.1.6",
    "ctr 0.9.2", "curve25519-dalek-derive 0.1.1", "der 0.7.10", "deranged 0.4.0", "digest 0.10.7", "ed25519 2.2.3",
    "equivalent 1.0.2", "form_urlencoded 1.2.1", "fs-err 2.11.0", "futures 0.3.31", "futures-channel 0.3.31",
    "futures-core 0.3.31", "futures-executor 0.3.31", "futures-io 0.3.31", "futures-macro 0.3.31",
    "futures-sink 0.3.31", "futures-task 0.3.31", "futures-util 0.3.31", "getrandom 0.2.16", "gloo-utils 0.1.7",
    "hashbrown 0.15.3", "hkdf 0.12.4", "hmac 0.12.1", "indexmap 2.9.0", "inout 0.1.4", "itoa 1.0.15", "js-sys 0.3.77",
    "keccak 0.1.5", "lazy_static 1.5.0", "libc 0.2.172", "log 0.3.9", "log 0.4.27", "minimal-lexical 0.2.1",
    "num-bigint-dig 0.8.4", "num-conv 0.1.0", "num-integer 0.1.46", "num-iter 0.1.45", "num-traits 0.2.19",
    "num_enum 0.7.3", "num_enum_derive 0.7.3", "num_threads 0.1.7", "once_cell 1.21.3", "password-hash 0.5.0",
    "paste 1.0.15", "pem-rfc7468 0.7.0", "percent-encoding 2.3.1", "pin-project-lite 0.2.16", "pin-utils 0.1.0",
    "pkcs1 0.7.5", "pkcs8 0.10.2", "powerfmt 0.2.0", "ppv-lite86 0.2.21", "pqcrypto-internals 0.2.10",
    "pqcrypto-mlkem 0.1.0", "pqcrypto-traits 0.3.5", "proc-macro-crate 3.3.0", "proc-macro2 1.0.95", "quote 1.0.40",
    "rand 0.8.5", "rand_chacha 0.3.1", "rand_core 0.6.4", "regex 1.11.1", "regex-automata 0.4.9", "regex-syntax 0.8.5",
    "rsa 0.9.8", "rustversion 1.0.21", "ryu 1.0.20", "serde 1.0.219", "serde-big-array 0.5.1", "serde_bytes 0.11.17",
    "serde_derive 1.0.219", "serde_derive_internals 0.28.0", "serde_json 1.0.140", "sha2 0.10.9", "sha3 0.10.8",
    "signature 2.2.0", "siphasher 0.3.11", "siphasher 1.0.1", "smallvec 1.15.0", "spki 0.7.3",
    "static_assertions 1.1.0", "syn 2.0.101", "thiserror 1.0.69", "thiserror 2.0.18", "thiserror-impl 1.0.69",
    "thiserror-impl 2.0.18", "time 0.3.41", "time-core 0.1.4", "time-macros 0.2.22", "toml 0.5.11",
    "toml_datetime 0.6.9", "toml_edit 0.22.26", "tsify 0.4.5", "tsify-macros 0.4.5", "typenum 1.18.0",
    "unicode-ident 1.0.18", "wasm-bindgen 0.2.100", "wasm-bindgen-backend 0.2.100", "wasm-bindgen-macro 0.2.100",
    "wasm-bindgen-macro-support 0.2.100", "wasm-bindgen-shared 0.2.100", "web-sys 0.3.77", "zerocopy 0.8.25",
    "zeroize 1.8.1", "zeroize_derive 1.4.2",
)

private val rustCratesMit = listOf(
    "aho-corasick 1.1.3", "bincode 1.3.3", "byteorder 1.5.0", "bytes 1.10.1", "generic-array 0.14.7", "libm 0.2.15",
    "lz4_flex 0.13.0", "memchr 2.7.4", "nom 7.1.3", "phf 0.11.3", "phf_shared 0.11.3", "serde-wasm-bindgen 0.5.0",
    "serde-wasm-bindgen 0.6.5", "slab 0.4.9", "spin 0.9.8", "tokio 1.45.1", "tokio-macros 2.5.0", "winnow 0.7.10",
)

internal val Components = listOf(
    Component("kit", "0eec7f1", License.Gpl3),
    Component("Tuta SDK", "366.261105.0 · libtutasdk.so", License.Gpl3),
    Component("Tuta Android app push code", "366.261105.0 · ported to Kotlin", License.Gpl3),
    Component("Jetpack Compose and Material 3", "BOM 2026.12.00", License.Apache2),
    Component("Material 3 adaptive", "1.3.0", License.Apache2),
    Component("AndroidX Core, Splashscreen, Activity, Lifecycle", "1.19.1 · 1.2.0 · 1.13.0 · 2.11.0", License.Apache2),
    Component("Navigation 3, Navigation Event", "1.2.2 · 1.2.0", License.Apache2),
    Component(
        "AndroidX support libraries", null, License.Apache2,
        listOf(
            "annotation 1.10.0", "annotation-experimental 1.5.1", "appcompat-resources 1.7.0", "arch core 2.2.0",
            "autofill 1.0.0", "collection 1.6.0", "concurrent-futures 1.1.0", "core-viewtree 1.0.0",
            "customview-poolingcontainer 1.0.0", "emoji2 1.7.0", "graphics-path 1.1.0", "graphics-shapes 1.0.1",
            "interpolator 1.0.0", "profileinstaller 1.4.0", "savedstate 1.5.0", "startup-runtime 1.2.0",
            "tracing 1.2.0", "vectordrawable 1.1.0", "versionedparcelable 1.1.1", "window 1.5.0",
        ),
    ),
    Component("Material Symbols", "Rounded", License.Apache2),
    Component("Kotlin standard library", "2.5.0", License.Apache2),
    Component("Kotlin coroutines", "1.11.0", License.Apache2),
    Component("kotlinx.serialization", "1.13.0", License.Apache2),
    Component("kotlinx.collections.immutable", "0.5.2", License.Apache2),
    Component("OkHttp", "5.5.1", License.Apache2),
    Component("Okio", "3.18.1", License.Apache2),
    Component("Guava ListenableFuture", "1.0", License.Apache2),
    Component("JSpecify", "1.0.0", License.Apache2),
    Component("JetBrains Java Annotations", "23.0.0", License.Apache2),
    Component("JNA", "5.19.1 · libjnidispatch.so", License.Apache2),
    Component("Rust standard library", "1.97.1", License.Apache2),
    Component("Tuta SDK Rust crates", null, License.Apache2, rustCratesApache),
    Component("jsoup", "1.24.1", License.Mit),
    Component("libffi", "JNA 5.19.1", License.Mit),
    Component("Tuta SDK Rust crates", null, License.Mit, rustCratesMit),
    Component("UniFFI", "0.27.1", License.Mpl2),
    Component("Public Suffix List", "OkHttp 5.5.1", License.Mpl2),
    Component("curve25519-dalek, ed25519-dalek, x25519-dalek", "4.1.3 · 2.1.1 · 2.0.1", License.Bsd3),
    Component("subtle", "2.6.1", License.Bsd3),
    Component("time-tz", "2.0.0", License.Bsd3),
    Component("arrayref", "0.3.9", License.Bsd2),
    Component("minicbor", "0.25.1", License.BlueOak),
    Component("unicode-ident", "1.0.18", License.Unicode3),
    Component("CLDR Windows time zones", "2021a", License.Unicode3),
    Component("Allo", "1.204", License.Ofl),
    Component("IANA Time Zone Database", "2022a", License.PublicDomain),
)

internal val LicenseGroups: List<Pair<License, List<Component>>> =
    License.entries.map { license -> license to Components.filter { it.license == license } }

/** Joins the hard-wrapped lines of each paragraph, so the text wraps to the screen width. */
internal fun licenseParagraphs(text: String): List<String> =
    text.split(Regex("\\n\\s*\\n")).map { paragraph -> paragraph.lines().joinToString(" ") { it.trim() }.trim() }.filter { it.isNotEmpty() }
