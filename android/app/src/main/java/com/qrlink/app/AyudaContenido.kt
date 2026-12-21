package com.qrlink.app

/** Textos del tutorial y de las preguntas frecuentes que se ven dentro de la app (sin ir a la web). */
object AyudaContenido {
    /** [ir]: pestaña a la que lleva el botón «Probar» (ENVIAR, OFRECER, RECIBIR); null si no hay botón. */
    class Paso(val titulo: String, val texto: String, val ir: String? = null, val boton: String? = null)
    class Pregunta(val q: String, val a: String, val ir: String? = null, val boton: String? = null)

    val pasos = listOf(
        Paso("Qué es OID",
            "OID pasa links, textos y archivos pequeños de un dispositivo a otro con un marcador propio (no es un QR) o con un código.\n\nNo se guarda nada: lo que envías se entrega y se borra."),
        Paso("Enviar a la computadora",
            "1. En la computadora abre oid-marker.vercel.app: verás un marcador y un código de números.\n2. Aquí, toca «+ Añadir» y elige un link, un texto, una imagen, un PDF u otro archivo (máximo 10 MB).\n3. Toca «Enviar con marcador» y apunta la cámara al marcador, o escribe el código y toca «Enviar con código».\n4. Compara el código de verificación de 4 cifras: debe ser igual en las dos pantallas.",
            "ENVIAR", "Probar en Enviar"),
        Paso("Enviar a otro móvil",
            "En «Ofrecer» escribe un texto o elige un documento (PDF, Word o Excel). Luego:\n• «Ofrecer con código»: te da 10 caracteres; la otra persona los escribe en Recibir.\n• «Ofrecer con marcador»: tu móvil muestra un marcador; la otra persona lo escanea desde Recibir.",
            "OFRECER", "Probar en Ofrecer"),
        Paso("Recibir",
            "En «Recibir» tienes tres formas:\n• «Recibir con el código»: escribe los 10 caracteres que te dieron.\n• «Recibir con marcador»: apunta la cámara a la pantalla de quien ofrece.\n• «Mostrar mi marcador»: tú lo muestras y quien envía lo escanea con «Enviar con marcador».\n\nAntes de aceptar, compara el código de 4 cifras.",
            "RECIBIR", "Probar en Recibir"),
        Paso("Canciones y playlists de ONX",
            "Si alguien comparte una canción, playlist o búsqueda desde la app ONX, escanea su marcador con «Recibir con marcador» o «Enviar con marcador». OID te dice qué es y pregunta antes de abrir ONX.\n\nNecesitas tener ONX instalada.",
            "RECIBIR", "Ir a Recibir"),
        Paso("Seguridad",
            "• Nada se abre solo: los links y archivos se muestran y tú decides.\n• Todo va cifrado de extremo a extremo: el servidor no ve el contenido.\n• Los programas (APK, EXE…) se rechazan.\n• Los marcadores y códigos duran 2 minutos."),
        Paso("Ayuda y ajustes",
            "En Ajustes cambias el color de la app y buscas actualizaciones. Si algo no te queda claro, abre «Preguntas» en esa misma sección: puedes buscar por palabra.")
    )

    val preguntas = listOf(
        Pregunta("¿Qué es un marcador OID?",
            "Un dibujo propio que lleva un número (25 bits). No es un QR: solo lo leen las apps que conocen su formato, como OID. Cambia cada pocos minutos."),
        Pregunta("¿Cuál es la diferencia entre Enviar, Ofrecer y Recibir?",
            "• Enviar: llevas algo a la versión web de OID en una computadora.\n• Ofrecer: pasas algo a otro móvil; tu móvil genera el código o el marcador.\n• Recibir: recibes algo de otro móvil (con código o escaneando su marcador)."),
        Pregunta("¿Cómo envío algo a la computadora?",
            "Abre oid-marker.vercel.app en la computadora. En la app, en Enviar, toca «+ Añadir», elige qué enviar y toca «Enviar con marcador» (apuntando al marcador de la pantalla) o «Enviar con código» (escribiendo los números).",
            "ENVIAR", "Ir a Enviar"),
        Pregunta("¿Cómo paso algo a otro móvil?",
            "En Ofrecer, escribe el texto o elige un documento y toca «Ofrecer con código» o «Ofrecer con marcador». La otra persona usa Recibir.",
            "OFRECER", "Ir a Ofrecer"),
        Pregunta("¿Qué puedo enviar y cuánto puede pesar?",
            "Desde Enviar: links, textos (hasta 2.000 caracteres), imágenes, PDF y otros archivos de hasta 10 MB. Las imágenes grandes se convierten a WebP. Desde Ofrecer: textos, links y documentos PDF, Word o Excel. No se envían programas."),
        Pregunta("¿Cómo agrego un link o un texto?",
            "Toca «+ Añadir link, texto o archivo» y elige Pegar, Link, Texto, Imagen, PDF u Otro archivo. También puedes usar «Compartir → OID» desde otras apps."),
        Pregunta("¿Qué es el código de verificación de 4 cifras?",
            "Aparece en las dos pantallas después de conectar. Si es igual, nadie se interpuso. Si es distinto, no aceptes ni envíes."),
        Pregunta("¿Está cifrado lo que envío?",
            "Sí, de extremo a extremo. El servidor solo ve datos cifrados: no ve el contenido ni el nombre del archivo."),
        Pregunta("¿Por qué no se abre solo el link que me llega?",
            "Para que nadie pueda mandarte a una web sin que lo apruebes. Se muestra la dirección y tú decides si pulsas Abrir."),
        Pregunta("¿Cuánto dura un marcador o un código?",
            "Unos 2 minutos. Después toca «Nuevo código» en la web o vuelve a ofrecer. Lo que se entrega se borra del servidor."),
        Pregunta("¿Cómo leo un marcador de canciones de ONX?",
            "Con «Recibir con marcador» (o «Enviar con marcador») apunta a la imagen. OID mostrará si es una canción, playlist o búsqueda y preguntará antes de abrir ONX. Necesitas ONX instalada.",
            "RECIBIR", "Ir a Recibir"),
        Pregunta("La cámara no lee el marcador",
            "Prueba a 20–40 cm, con el móvil firme, sin reflejos y con el brillo de la otra pantalla alto. Si no se logra, usa el código escrito."),
        Pregunta("Dice «Demasiadas peticiones»",
            "El servidor limita cuántas veces puedes usarlo por minuto y cuántos megas por hora. Espera un minuto y vuelve a intentar."),
        Pregunta("¿Por qué rechaza mi archivo?",
            "Porque pesa más de 10 MB o es un programa (APK, EXE, instaladores, scripts). OID solo envía documentos, imágenes y texto."),
        Pregunta("¿Cómo actualizo la app?",
            "En Ajustes toca «Buscar actualización». Solo se descargan las versiones oficiales y se comprueba su huella antes de instalar.")
    )
}
