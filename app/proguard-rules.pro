# BouncyCastle is used only through its lightweight API (no JCA provider / reflection).
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**
# PeterO CBOR references some optional JDK classes.
-dontwarn com.upokecenter.**
