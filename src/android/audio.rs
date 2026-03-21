use cpal::traits::{DeviceTrait, HostTrait, StreamTrait};
use std::sync::mpsc;
use std::thread;
use std::net::UdpSocket;

/// Starts a UDP listener that receives PCM audio samples and plays them via CPAL (Android native audio)
pub fn start_audio_server() {
    thread::spawn(|| {
        let host = cpal::default_host();
        let device = host.default_output_device().expect("No output device available");

        // Use a common configuration that pulse audio can stream to
        let config = cpal::StreamConfig {
            channels: 2,
            sample_rate: cpal::SampleRate(44100),
            buffer_size: cpal::BufferSize::Default,
        };

        // We'll receive audio data on localhost:4711
        let socket = UdpSocket::bind("127.0.0.1:4711").expect("Failed to bind audio UDP socket");
        socket.set_nonblocking(true).expect("Failed to set non-blocking");

        let (tx, rx) = mpsc::channel::<Vec<i16>>();

        // Start playback stream
        let stream = device.build_output_stream(
            &config,
            move |data: &mut [i16], _: &cpal::OutputCallbackInfo| {
                // Try to get data from our receiver, otherwise fill with silence
                if let Ok(incoming) = rx.try_recv() {
                    let len = data.len().min(incoming.len());
                    data[..len].copy_from_slice(&incoming[..len]);
                    // If buffer wasn't full, fill the rest with silence
                    if len < data.len() {
                        for sample in data.iter_mut().skip(len) {
                            *sample = 0;
                        }
                    }
                } else {
                    for sample in data.iter_mut() {
                        *sample = 0;
                    }
                }
            },
            |err| log::error!("An error occurred on the output audio stream: {}", err),
            None,
        ).expect("Failed to build output audio stream");

        stream.play().expect("Failed to play output audio stream");
        log::info!("Started native Android audio server on UDP port 4711");

        let mut buf = [0u8; 8192];
        loop {
            if let Ok((size, _)) = socket.recv_from(&mut buf) {
                // Convert bytes back to i16 samples
                // Note: PulseAudio simple protocol network sink uses little endian
                let samples: Vec<i16> = buf[..size]
                    .chunks_exact(2)
                    .map(|chunk| i16::from_le_bytes([chunk[0], chunk[1]]))
                    .collect();

                let _ = tx.send(samples);
            } else {
                thread::sleep(std::time::Duration::from_millis(5));
            }
        }
    });
}
