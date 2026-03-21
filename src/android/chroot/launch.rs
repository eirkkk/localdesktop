use super::process::ChrootProcess;
use crate::android::utils::application_context::get_application_context;
use std::sync::Arc;
use std::thread;

pub fn launch() {
    thread::spawn(move || {
        // Clean up potential leftover files for display :1
        ChrootProcess {
            command: "rm -f /tmp/.X1-lock".into(),
            user: None,
            log: None,
        }
        .run();
        ChrootProcess {
            command: "rm -f /tmp/.X11-unix/X1".into(),
            user: None,
            log: None,
        }
        .run();

        let local_config = get_application_context().local_config;
        let username = local_config.user.username;

        ChrootProcess {
            command: local_config.command.launch,
            user: Some(username),
            log: Some(Arc::new(|it| log::trace!("{}", it))),
        }
        .run();
    });
}
