//! The part Zygisk loads into every app that starts. Not Gboard (nearly always): it is unloaded at once. Gboard: the root half
//! sends the panel (deck.dex, java/), this part starts it (`Start.begin`) and goes too. The panel is read anew at every start of Gboard, so a
//! new one needs no restart of the phone.

#[allow(dead_code)]
mod zygisk_api;

use std::ffi::{c_char, c_int, c_void, CStr, CString};
use std::io::Read;
use std::os::fd::{AsRawFd, FromRawFd};
use std::os::unix::net::UnixStream;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};
use zygisk_api::{text, Api, AppArgs, Env, Module, Obj, Opt, Table};

const APP: &str = "com.google.android.inputmethod.latin";
const DIR: &str = "/data/adb/modules/nextboard";

static API: OnceLock<Api> = OnceLock::new();
/// The JNIEnv of the thread Zygisk calls us on.
static ENV: AtomicUsize = AtomicUsize::new(0);
static DEX: Mutex<Vec<u8>> = Mutex::new(Vec::new());

#[link(name = "log")]
extern "C" { fn __android_log_write(priority: c_int, tag: *const c_char, text: *const c_char) -> c_int; }
/// [priority]: 4 is information, 6 an error.
fn log(priority: c_int, s: String) { if let Ok(s) = CString::new(s) { unsafe { __android_log_write(priority, c"nextboard".as_ptr(), s.as_ptr()) }; } }

fn unload() { if let Some(a) = API.get() { a.set_option(Opt::DlcloseModule); } }

/// The panel, as the root half sends it: its size, then so many bytes. Never read to the end: ReZygisk's root process keeps a copy of the first connection
/// after each start of the phone, so that one has no end, and Gboard was without the panel until it started again.
fn receive(mut s: UnixStream) -> Option<Vec<u8>> {
    let mut size = [0; 4];
    s.read_exact(&mut size).ok()?;
    let size = u32::from_le_bytes(size);
    let mut dex = Vec::new();
    s.take(size.into()).read_to_end(&mut dex).ok()?;
    (dex.len() == size as usize).then_some(dex)
}

extern "C" fn pre_app(_: *mut c_void, args: *mut c_void) {
    let Some(api) = API.get() else { return };
    let matched = unsafe {
        AppArgs::read(args, api.version)
            .and_then(|a| a.nice_name.as_ref().and_then(|s| text(ENV.load(Ordering::Relaxed) as Env, *s)))
            .is_some_and(|n| n == APP)
    };
    if !matched { unload(); return; }
    let since = Instant::now();
    let mut why = "is not there";
    let mut loaded = None;
    for attempt in 0..3 {
        let dex = (|| {
            why = "is not there";
            let s = api.companion()?;
            why = "did not send it all";
            s.set_read_timeout(Some(Duration::from_secs(10))).ok()?;
            let dex = receive(s)?;
            why = "sent none";
            dex.starts_with(b"dex\n").then_some(dex)
        })();
        if let Some(d) = dex { loaded = Some(d); break; }
        if attempt < 2 { std::thread::sleep(Duration::from_millis(150)); }
    }
    match loaded {
        Some(d) => { log(4, format!("got the panel in {} ms", since.elapsed().as_millis())); if let Ok(mut s) = DEX.lock() { *s = d } }
        None => { log(6, format!("no panel, the root half {why}, after {} ms", since.elapsed().as_millis())); unload() }
    }
}

extern "C" fn post_app(_: *mut c_void, _: *const c_void) {
    let dex = DEX.lock().map(|mut d| std::mem::take(&mut *d)).unwrap_or_default();
    if dex.is_empty() { return; }
    if unsafe { start(ENV.load(Ordering::Relaxed) as Env, &dex) }.is_none() { log(6, "the panel did not start".into()); }
    else { log(4, "zygisk: started".into()); }
    unload();
}

/// Android's own code calls us here, so its hidden parts are open to us; the panel gets the few it needs. Then its classes are loaded and run.
unsafe fn start(env: Env, dex: &[u8]) -> Option<()> {
    // places in the JNI table (jni.h)
    macro_rules! jni { ($n:literal, $($t:ty),* => $r:ty) => { std::mem::transmute::<*const c_void, extern "C" fn(Env, $($t),*) -> $r>((**env)[$n]) } }
    type S = *const c_char;
    let bad = jni!(228, => u8);
    let ok = |o: Obj| {
        if bad(env) != 0 { jni!(16, => ())(env); jni!(17, => ())(env); return None; }
        (!o.is_null()).then_some(o)
    };
    let class = |n: &CStr| ok(jni!(6, S => Obj)(env, n.as_ptr()));
    let method = |c: Obj, n: &CStr, t: &CStr| ok(jni!(33, Obj, S, S => Obj)(env, c, n.as_ptr(), t.as_ptr()));
    let fixed = |c: Obj, n: &CStr, t: &CStr| ok(jni!(113, Obj, S, S => Obj)(env, c, n.as_ptr(), t.as_ptr()));
    let string = |s: &CStr| ok(jni!(167, S => Obj)(env, s.as_ptr()));
    let none: [Obj; 0] = [];

    let vm = class(c"dalvik/system/VMRuntime")?;
    let run = ok(jni!(116, Obj, Obj, *const Obj => Obj)(env, vm, fixed(vm, c"getRuntime", c"()Ldalvik/system/VMRuntime;")?, none.as_ptr()))?;
    // Include broad prefixes so we never clobber hidden API exemptions already installed by LSPosed or other modules (e.g. GlassLayer, KeyFlux).
    let open = [c"Landroid/", c"Lcom/", c"Ldalvik/", c"Llibcore/",
        c"Landroid/app/ActivityThread", c"Landroid/app/LoadedApk;", c"Landroid/inputmethodservice/InputMethodService;", c"Landroid/inputmethodservice/AbstractInputMethodService;",
        c"Lcom/android/internal/inputmethod/IInputMethod$StartInputParams;", c"Landroid/graphics/Typeface;", c"Landroid/os/Handler;"];
    let list = ok(jni!(172, c_int, Obj, Obj => Obj)(env, open.len() as c_int, class(c"java/lang/String")?, std::ptr::null_mut()))?;
    for (i, s) in open.iter().enumerate() { jni!(174, Obj, c_int, Obj => ())(env, list, i as c_int, string(s)?); }
    let exempt = method(vm, c"setHiddenApiExemptions", c"([Ljava/lang/String;)V")?;
    jni!(63, Obj, Obj, *const Obj => ())(env, run, exempt, [list].as_ptr());
    ok(run)?;

    let bytes = ok(jni!(176, c_int => Obj)(env, dex.len() as c_int))?;
    jni!(208, Obj, c_int, c_int, *const u8 => ())(env, bytes, 0, dex.len() as c_int, dex.as_ptr());
    let buffer = class(c"java/nio/ByteBuffer")?;
    let wrapped = ok(jni!(116, Obj, Obj, *const Obj => Obj)(env, buffer, fixed(buffer, c"wrap", c"([B)Ljava/nio/ByteBuffer;")?, [bytes].as_ptr()))?;
    let loader = class(c"dalvik/system/InMemoryDexClassLoader")?;
    let init = method(loader, c"<init>", c"(Ljava/nio/ByteBuffer;Ljava/lang/ClassLoader;)V")?;
    let own = ok(jni!(30, Obj, Obj, *const Obj => Obj)(env, loader, init, [wrapped, std::ptr::null_mut()].as_ptr()))?;
    let find = method(loader, c"loadClass", c"(Ljava/lang/String;)Ljava/lang/Class;")?;
    let entry = ok(jni!(36, Obj, Obj, *const Obj => Obj)(env, own, find, [string(c"dev.nextboard.Start")?].as_ptr()))?;
    jni!(143, Obj, Obj, *const Obj => ())(env, entry, fixed(entry, c"begin", c"()V")?, none.as_ptr());
    ok(entry).map(drop)
}

/// What we register with. In the library itself and not allocated: it is gone when the library is.
static mut RECORD: Module = Module { version: 0, this: std::ptr::null_mut(), pre_app, post_app, pre_server, post_server };
extern "C" fn pre_server(_: *mut c_void, _: *mut c_void) { unload(); }
extern "C" fn post_server(_: *mut c_void, _: *const c_void) {}

#[no_mangle]
unsafe extern "C" fn zygisk_module_entry(table: *mut Table, env: Env) {
    ENV.store(env as usize, Ordering::Relaxed);
    if let Some(api) = Api::register(table, std::ptr::addr_of_mut!(RECORD)) { let _ = API.set(api); }
}

/// The root half. Switched off in the root app: nothing, already from Gboard's next start on.
#[no_mangle]
unsafe extern "C" fn zygisk_companion_entry(fd: c_int) {
    let s = UnixStream::from_raw_fd(fd);
    let since = Instant::now();
    // a size of 0 is an answer too, Gboard waits for one
    let dex = if std::path::Path::new(DIR).join("disable").exists() { Vec::new() } else { std::fs::read(format!("{DIR}/deck.dex")).unwrap_or_default() };
    let all = [&(dex.len() as u32).to_le_bytes()[..], &dex].concat();
    let mut left = &all[..];
    // a plain write to a side that hung up would end this process
    while !left.is_empty() {
        let n = libc::send(s.as_raw_fd(), left.as_ptr().cast(), left.len(), libc::MSG_NOSIGNAL);
        if n <= 0 { return log(6, format!("root half: nobody waits after {} ms", since.elapsed().as_millis())); }
        left = &left[n as usize..];
    }
    log(4, format!("root half: sent in {} ms", since.elapsed().as_millis()));
}

/// For test/probe.sh: runs the start code in a process of its own, with the panel the variable NEXTBOARD_DEX names.
#[cfg(feature = "probe")]
#[no_mangle]
unsafe extern "C" fn JNI_OnLoad(vm: *mut *const [*const c_void; 8], _: *mut c_void) -> c_int {
    let mut env: Env = std::ptr::null_mut();
    std::mem::transmute::<*const c_void, extern "C" fn(*mut *const [*const c_void; 8], *mut Env, c_int) -> c_int>((**vm)[6])(vm, &mut env, 0x10006);
    let dex = std::env::var("NEXTBOARD_DEX").ok().and_then(|p| std::fs::read(p).ok()).unwrap_or_default();
    println!("start code: {:?}, with half a panel: {:?}", start(env, &dex), start(env, &dex[..dex.len() / 2]));
    0x10006
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

    #[test]
    fn the_panel_comes_also_when_the_connection_never_ends() {
        let dex: Vec<u8> = (0..600_000).map(|i| i as u8).collect();
        let all = |size: usize| [&(size as u32).to_le_bytes()[..], &dex].concat();
        let get = |sent: Vec<u8>, stays_open: bool| {
            let (ours, theirs) = UnixStream::pair().unwrap();
            ours.set_read_timeout(Some(Duration::from_millis(500))).unwrap();
            let copy = stays_open.then(|| theirs.try_clone().unwrap());
            let t = std::thread::spawn(move || (&theirs).write_all(&sent));
            let (since, got) = (Instant::now(), receive(ours));
            let _ = t.join();
            drop(copy);
            (got, since.elapsed() < Duration::from_millis(400))
        };
        assert_eq!(get(all(dex.len()), true), (Some(dex.clone()), true), "a copy stays open, like with ReZygisk");
        assert_eq!(get(all(dex.len()), false), (Some(dex.clone()), true));
        assert_eq!(get(vec![0; 4], true), (Some(Vec::new()), true), "switched off");
        assert_eq!(get(all(dex.len() + 1), false).0, None, "half a file is none");
        assert_eq!(get(all(dex.len() + 1), true).0, None);
        assert_eq!(get(vec![1, 2], false).0, None);
    }
}
