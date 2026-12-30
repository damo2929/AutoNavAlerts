# Mapbox's libraries bring their own keep rules.
# Annotations its Directions models were compiled with; nothing reads them at run time.
-dontwarn com.google.auto.value.AutoValue
-dontwarn com.google.auto.value.AutoValue$Builder
