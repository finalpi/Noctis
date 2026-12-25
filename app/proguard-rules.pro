# Preserve LSPosed API 101/102 module entry and hook runtime
-keep class io.github.noctis.xposed.** { *; }
-keep class io.github.libxposed.** { *; }
-dontwarn io.github.libxposed.**

# Preserve data models / codecs / IPC used across system_server & app
-keep class io.github.noctis.model.** { *; }
-keep class io.github.noctis.config.ConfigCodec { *; }
-keep class io.github.noctis.config.NoctisRpcProtocol { *; }
-keep class io.github.noctis.service.SystemRpcClient { *; }
