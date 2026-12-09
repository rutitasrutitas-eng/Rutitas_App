-dontwarn **

# Rutitas: modelos que Gson lee o escribe por reflexion. Sin estas reglas,
# R8 cambiaria los nombres de los campos y las respuestas del Backend fallarian.
-keep class mx.edu.uttt.rutitas.network.** { *; }
-keep class mx.edu.uttt.rutitas.maps.MapsCoordinateWire { *; }
-keep class mx.edu.uttt.rutitas.maps.MapsPlaceWire { *; }
-keep class mx.edu.uttt.rutitas.maps.MapsSearchWire { *; }
-keep class mx.edu.uttt.rutitas.maps.MapsDirectionsWire { *; }
-keep class mx.edu.uttt.rutitas.profilephoto.ProfilePhotoWire { *; }
-keep class mx.edu.uttt.rutitas.moderation.TextModerationRequestWire { *; }
-keep class mx.edu.uttt.rutitas.moderation.ModerationResultWire { *; }
-keep class mx.edu.uttt.rutitas.database.RouteEntity { *; }

# Retrofit necesita los tipos genericos y las anotaciones en tiempo de ejecucion.
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
