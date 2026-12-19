package com.rutaclara.android

import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

/**
 * Identidad determinista de una oferta individual basada en el contenido
 * visible de su tarjeta/detalle. No depende de la posición vertical.
 *
 * El servicio debe pasar únicamente el texto recogido dentro del contenedor
 * de una tarjeta (o del detalle individual), nunca el texto agregado de un
 * listado con varias ofertas.
 */
object OfferIdentity {
  fun fromVisibleContent(packageName: String, visibleContent: String): String? {
    val pkg = packageName.trim().lowercase(Locale.ROOT)
    val canonical = canonicalize(visibleContent)
    if (pkg.isBlank() || canonical.length < 8) return null

    val digest = MessageDigest.getInstance("SHA-256")
      .digest("$pkg|$canonical".toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    return "$pkg|$digest"
  }

  internal fun canonicalize(value: String): String =
    Normalizer.normalize(value.lowercase(Locale("es", "CO")), Normalizer.Form.NFD)
      .replace(Regex("\\p{Mn}+"), "")
      .replace(Regex("[\\u00A0\\u202F]"), " ")
      .replace(Regex("\\s+"), " ")
      .trim()
}
