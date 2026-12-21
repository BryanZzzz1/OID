// Prueba cruzada del cifrado: la app (Kotlin, OidDetector/Cifrado.kt en el verificador JVM) cifra y la web (public/cifrado.js) descifra.
// Uso:  node tools/test_cifrado.js preparar <carpeta>   -> crea claves y el texto claro
//       (cifrar con el verificador:  gradlew run --args="cifrar <pub> 12345 <carpeta>/plano.bin <carpeta>/sobre.json")
//       node tools/test_cifrado.js comprobar <carpeta>  -> descifra y compara
const fs = require("fs"), path = require("path");
const C = require("../public/cifrado.js");
const [modo, dir] = process.argv.slice(2);
const CODIGO = 12345;
(async () => {
  if (modo === "preparar") {
    const k = await C.oidNuevaClave(true);
    const jwk = await crypto.subtle.exportKey("jwk", k.priv);
    fs.writeFileSync(path.join(dir, "clave.json"), JSON.stringify({ jwk, pub: k.pub }));
    fs.writeFileSync(path.join(dir, "pub.txt"), k.pub);
    const archivo = Buffer.alloc(300000); for (let i = 0; i < archivo.length; i++) archivo[i] = (i * 31 + 7) & 255;
    const meta = Buffer.from(JSON.stringify({ k: "file", n: "informe ñandú 👋.pdf", t: "application/pdf", m: 1700000000000, h: require("crypto").createHash("sha256").update(archivo).digest("hex") }), "utf8");
    const n = Buffer.alloc(4); n.writeUInt32BE(meta.length);
    fs.writeFileSync(path.join(dir, "plano.bin"), Buffer.concat([n, meta, archivo]));
    fs.writeFileSync(path.join(dir, "archivo.bin"), archivo);
    console.log(k.pub);
  } else {
    const { jwk, pub } = JSON.parse(fs.readFileSync(path.join(dir, "clave.json")));
    const priv = await crypto.subtle.importKey("jwk", jwk, { name: "ECDH", namedCurve: "P-256" }, false, ["deriveBits"]);
    const claves = { priv, pubRaw: C.oidDeB64(pub), pub };
    const sobre = JSON.parse(fs.readFileSync(path.join(dir, "sobre.json")));
    const r = await C.oidDescifrar(claves, CODIGO, sobre);
    const orig = fs.readFileSync(path.join(dir, "archivo.bin"));
    const igual = Buffer.compare(Buffer.from(r.datos), orig) === 0;
    console.log("meta:", JSON.stringify(r.meta));
    console.log("archivo idéntico:", igual, "| verificación web:", r.sas, "app:", sobre.sas, r.sas === sobre.sas ? "(coinciden)" : "(DIFIEREN)");
    // manipulación: un bit cambiado debe rechazarse
    const mal = Object.assign({}, sobre); const ct = C.oidDeB64(sobre.ct); ct[100] ^= 1; mal.ct = C.oidB64(ct);
    let rechazado = false; try { await C.oidDescifrar(claves, CODIGO, mal); } catch (e) { rechazado = true; }
    console.log("sobre manipulado rechazado:", rechazado);
    let otro = false; try { await C.oidDescifrar(claves, CODIGO + 1, sobre); } catch (e) { otro = true; }
    console.log("código de sesión distinto rechazado:", otro);
    process.exit(igual && r.sas === sobre.sas && rechazado && otro ? 0 : 1);
  }
})();
