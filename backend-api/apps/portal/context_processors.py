"""Tema visual del portal: naranja por defecto; cada usuario elige el suyo y se guarda en su cuenta."""

THEMES = ("naranja", "gris")
DEFAULT_THEME = "naranja"


def theme(request):
    user = getattr(request, "user", None)
    value = getattr(user, "ui_theme", DEFAULT_THEME) if user is not None and user.is_authenticated else DEFAULT_THEME
    return {"pt_theme": value if value in THEMES else DEFAULT_THEME}
