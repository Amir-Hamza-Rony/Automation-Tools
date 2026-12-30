# Add project-specific ProGuard rules here.
# The debug build does not minify; release is not minified by default.

# Keep the TOTP / cookie parser pure Kotlin classes (they are only used reflectively nowhere)
-keep class com.ronys.blacksky.session.CookieParser { *; }
-keep class com.ronys.blacksky.tools.TotpGenerator { *; }
-keep class com.ronys.blacksky.tools.IdentityGenerator { *; }
-keep class com.ronys.blacksky.tools.FormInjector { *; }
-keep class com.ronys.blacksky.tools.SmsProviderClient { *; }
-keep class com.ronys.blacksky.infra.ClipboardHelper { *; }
-keep class com.ronys.blacksky.infra.PrefsStore { *; }
