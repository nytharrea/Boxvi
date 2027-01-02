#![forbid(unsafe_code)]

pub mod client;
pub mod downloader;
pub mod updates;

pub use client::ApiClients;
pub use downloader::{DownloadManager, compute_file_md5};
pub use updates::check_latest_release;
