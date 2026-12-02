# Jsoup / OkHttp 는 난독화하지 않아도 되며, 릴리스 빌드는 minify 를 끕니다.
-keep class org.jsoup.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
