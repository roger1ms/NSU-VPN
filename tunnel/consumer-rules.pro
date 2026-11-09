# JNI: имена нативных методов должны остаться такими же, как в libwg-go.so.
-keepclasseswithmembernames class org.amnezia.awg.GoBackend {
    native <methods>;
}
