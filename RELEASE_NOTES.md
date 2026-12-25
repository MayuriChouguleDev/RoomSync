# RoomSync v2.0.0-rc.1

Private evaluation candidate for review against main. No public release or automatic deployment.

- Permanent deletion requires fresh password verification and a typed confirmation. It clears both sides of private conversations. Deactivation is still available separately.
- Flyway V12 adds a durable queue for private photo removal. The database remains authoritative. A private AWS S3 readback mirror and MapTiler locality lookup are optional environment settings.
- Expanded browser coverage includes accommodation confirmation by message, account isolation after deletion, WebKit mobile emulation and accessible forms.
- The private Render Blueprint and operator deployment gate are separate from the demo configuration.

Review the entire feature branch including session handling, vacancies, WebRTC, visit approval, billing sandbox, dependency upgrades, and migrations through V12. Build React before Java because generated bundles and runtime jars are no longer tracked. Review LAUNCH.md, SECURITY.md, DEPLOYMENT.md and TEST_REPORT.md before promotion. A schema-compatible rollback must preserve the deletion queue and must never resurrect deleted accounts. Physical devices, real providers, recovery reconciliation and legal approval remain open.
