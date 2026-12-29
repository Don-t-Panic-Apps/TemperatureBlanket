// Chi ha il telefono in italiano arriva alla pagina italiana, a meno che abbia già scelto l'inglese.
try {
  if (!sessionStorage.lingua && (navigator.language || "").toLowerCase().startsWith("it")) location.replace("it/" + location.hash)
} catch (e) {}
