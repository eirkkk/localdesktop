use crate::android::utils::application_context::get_application_context;
use crate::core::config;
use std::io::{BufRead, BufReader};
use std::process::{Command, Output, Stdio};
use std::sync::Arc;
use winit::platform::android::activity::AndroidApp;

pub type Log = Arc<dyn Fn(String) + Send + Sync>;

/// Runs a shell command inside the chroot environment using `su`.
///
/// - `command`: The shell command to execute (passed to `sh -c`).
/// - `user`: The user to run as. Defaults to `"root"` when `None`.
/// - `log`: Optional stdout line callback. When set, stdout is streamed line-by-line
///   to the callback. When `None`, stdout/stderr are captured.
pub struct ChrootProcess {
    pub command: String,
    pub user: Option<String>,
    pub log: Option<Log>,
}

impl ChrootProcess {
    pub fn is_supported(_android_app: &AndroidApp) -> bool {
        // Check if `su` is available on the device
        let output = Command::new("su")
            .arg("-c")
            .arg("echo root_access_granted")
            .output();

        match output {
            Ok(o) => {
                let stdout = String::from_utf8_lossy(&o.stdout);
                stdout.contains("root_access_granted")
            }
            Err(_) => false,
        }
    }

    fn setup_mounts() {
        let rootfs = config::CHROOT_FS_ROOT;

        // Setup necessary mounts for chroot
        let mounts = vec![
            ("proc", "proc", "proc"),
            ("sysfs", "sys", "sysfs"),
            ("devtmpfs", "dev", "devtmpfs"),
            ("devpts", "dev/pts", "devpts"),
            ("tmpfs", "tmp", "tmpfs"),
        ];

        for (fstype, target, _) in mounts {
            let target_path = format!("{}/{}", rootfs, target);
            // Create directory if it doesn't exist
            let _ = Command::new("su")
                .arg("-c")
                .arg(format!("mkdir -p {}", target_path))
                .output();

            // Check if already mounted
            let is_mounted = Command::new("su")
                .arg("-c")
                .arg(format!("mount | grep {}", target_path))
                .output()
                .map(|o| !o.stdout.is_empty())
                .unwrap_or(false);

            if !is_mounted {
                let _ = Command::new("su")
                    .arg("-c")
                    .arg(format!("mount -t {} {} {}", fstype, fstype, target_path))
                    .output();
            }
        }
    }

    pub fn run(self) -> Output {
        Self::setup_mounts();

        let user = self.user.as_deref().unwrap_or("root");
        let rootfs = config::CHROOT_FS_ROOT;

        let mut su_cmd = String::new();

        // Enter chroot and set up environment variables
        su_cmd.push_str(&format!("chroot {} /bin/sh -c '", rootfs));

        su_cmd.push_str("export LANG=C.UTF-8; ");
        su_cmd.push_str("export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:/system/bin:/system/xbin; ");
        su_cmd.push_str("export TMPDIR=/tmp; ");

        if user == "root" {
            su_cmd.push_str("export HOME=/root; ");
            su_cmd.push_str("export USER=root; ");
            su_cmd.push_str("export LOGNAME=root; ");
            su_cmd.push_str(&self.command);
        } else {
            su_cmd.push_str(&format!("export HOME=/home/{}; ", user));
            su_cmd.push_str(&format!("export USER={}; ", user));
            su_cmd.push_str(&format!("export LOGNAME={}; ", user));
            su_cmd.push_str(&format!("runuser -u {} -- sh -c \"{}\"", user, self.command.replace("\"", "\\\"")));
        }

        su_cmd.push_str("'");

        let mut process = Command::new("su");
        process.arg("-c").arg(&su_cmd);

        if let Some(log) = self.log {
            let mut child = process
                .stdout(Stdio::piped())
                .stderr(Stdio::inherit())
                .spawn()
                .expect("Failed to run command");

            let reader = BufReader::new(child.stdout.take().unwrap());
            for line in reader.lines() {
                let line = line.unwrap();
                log(line);
            }

            child
                .wait_with_output()
                .expect("Failed to wait for command")
        } else {
            process.output().expect("Failed to run command")
        }
    }
}
