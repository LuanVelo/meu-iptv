# kotlinx.serialization usa JsonElement (sem classes @Serializable por enquanto): nada a manter.
# O core usa a API XmlPullParser fornecida pelo Android.
-dontwarn org.xmlpull.v1.**

# JmDNS loga via SLF4J; sem implementação de log no app.
-dontwarn org.slf4j.**
-dontwarn javax.jmdns.**
