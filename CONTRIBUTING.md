# Contributing to LocalMind

Contributions are welcome! Please keep these core invariants intact:
1. Never add `INTERNET` permission, cloud APIs, analytics, or silent downloads.
2. Preserve 1-indexed PDF page citations and the exact unsupported-answer message.
3. Keep Gradle memory settings compatible with 4 GB RAM hosts.
4. Run `gradle :app:testDebugUnitTest :app:assembleRelease` before opening a PR.
