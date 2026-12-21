// Límites del buzón. El archivo viaja en base64 dentro de un JSON y Vercel admite 4,5 MB por petición/respuesta:
// 3 MB de archivo ocupan ~4,1 MB una vez codificados. Se puede bajar con la variable de entorno MAX_ARCHIVO (bytes).
exports.MAX_TEXTO = 2000;
exports.MAX_ARCHIVO = Math.min(Number(process.env.MAX_ARCHIVO) || 3000000, 3200000);
// Tamaño máximo del texto cifrado en base64: archivo + cabecera de metadatos (~8 KB) + etiqueta GCM, codificado en base64
exports.MAX_SOBRE = Math.ceil((exports.MAX_ARCHIVO + 8192 + 16) / 3) * 4;

// Archivos grandes: se parten en trozos cifrados que se guardan aparte (la petición máxima de Vercel es de 4,5 MB).
exports.TROZO = 2000000;                                               // bytes de datos por trozo (antes de cifrar)
exports.MAX_GRANDE = Math.min(Number(process.env.MAX_GRANDE) || 10000000, 52000000);   // tamaño máximo del archivo original
exports.MAX_TROZOS = Math.ceil(exports.MAX_GRANDE / exports.TROZO) + 2;
exports.MAX_TROZO_B64 = Math.ceil((exports.TROZO + 16) / 3) * 4;
