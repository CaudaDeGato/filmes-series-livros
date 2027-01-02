# As bibliotecas usadas já trazem as próprias regras.

# O ML Kit cria estas classes pelo nome. A regra dele guarda a classe, mas o R8 atual tira o construtor, e a tradução falha.
-keepclassmembers class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
