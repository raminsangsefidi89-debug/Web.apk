fn main() {
    println!("cargo:rerun-if-changed=ui/main.slint");
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") {
        slint_build::compile("ui/main.slint").expect("could not compile the Slint UI");
    }
}
