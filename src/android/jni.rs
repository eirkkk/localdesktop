use crate::android::chroot::launch::launch;
use jni::objects::{JClass, JObject, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use ndk::native_window::NativeWindow;

static mut WINDOW: Option<NativeWindow> = None;

#[no_mangle]
pub extern "C" fn Java_app_polarbear_MainActivity_onSurfaceCreated(
    mut env: JNIEnv,
    _class: JClass,
    surface: JObject,
) {
    let window = unsafe { NativeWindow::from_surface(env.get_native_interface(), surface.into_raw()) };
    if let Ok(w) = window {
        unsafe {
            WINDOW = Some(w.clone());
        }
        log::info!("NativeWindow created and stored successfully.");
        // We'd pass `w` down to the Smithay backend here to spin up the EGL context and renderer
    } else {
        log::error!("Failed to extract NativeWindow from Android Surface.");
    }
}

#[no_mangle]
pub extern "C" fn Java_app_polarbear_MainActivity_onPointerEvent(
    mut _env: JNIEnv,
    _class: JClass,
    x: f32,
    y: f32,
    action: i32,
) {
    // Action 0 = Down, 1 = Up, 2 = Move
    // Forward pointer events to Smithay / Wayland clients
    log::debug!("Pointer Event: x={}, y={}, action={}", x, y, action);
}

#[no_mangle]
pub extern "C" fn Java_app_polarbear_MainActivity_onKeyEvent(
    mut _env: JNIEnv,
    _class: JClass,
    keycode: i32,
    action: i32,
) {
    // Action 0 = Down, 1 = Up
    // Forward keyboard events to Smithay / Wayland clients
    log::debug!("Key Event: keycode={}, action={}", keycode, action);
}

#[no_mangle]
pub extern "C" fn Java_app_polarbear_MainActivity_onSurfaceDestroyed(
    mut _env: JNIEnv,
    _class: JClass,
) {
    unsafe {
        WINDOW = None;
    }
    log::info!("NativeWindow destroyed and removed.");
}

#[no_mangle]
pub extern "C" fn Java_app_polarbear_MainActivity_startLinuxEnvironment(
    mut env: JNIEnv,
    _class: JClass,
    distro: JString,
) -> jstring {
    let distro_name: String = env
        .get_string(&distro)
        .expect("Couldn't get java string!")
        .into();

    log::info!("Starting linux environment for distro: {}", distro_name);

    // Start Android native audio listener
    crate::android::audio::start_audio_server();

    // Launch chroot process
    launch();

    let output = env
        .new_string(format!("Successfully started {}", distro_name))
        .expect("Couldn't create java string!");

    output.into_raw()
}

#[no_mangle]
pub extern "C" fn Java_app_polarbear_MainActivity_initLogger(
    mut _env: JNIEnv,
    _class: JClass,
) {
    android_logger::init_once(
        android_logger::Config::default().with_max_level(log::LevelFilter::Info),
    );
    log::info!("Rust logger initialized via JNI");
}
