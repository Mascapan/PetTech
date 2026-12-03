"""Mejoras de diciembre: permiso de 1 hora, atención «Finalizada», apertura automática de la ficha y temas."""
from datetime import timedelta

from django.urls import reverse
from django.utils import timezone

from apps.access_control import services as access
from apps.access_control.models import AccessRequest, AuditEvent
from apps.accounts.models import User
from apps.clinics.models import ProfessionalMembership
from apps.core.tests.helpers import DEFAULT_PASSWORD, make_clinic
from apps.pets.models import Pet

from .test_portal import PortalTestCase


class FinishAndAutoOpenTests(PortalTestCase):
    def setUp(self):
        super().setUp()
        self.pro = User.objects.create_user("vet@pettech.test", DEFAULT_PASSWORD, full_name="Dra. Muñoz",
                                            role=User.Role.PROFESSIONAL)
        ProfessionalMembership.objects.create(professional=self.pro, clinic=self.clinic, is_verified=True)

    def test_autorizacion_dura_una_hora(self):
        req = access.request_access(self.pro, self.pet.public_code)
        access.decide(self.tutor, req.pk, approve=True)
        req.refresh_from_db()
        self.assertAlmostEqual((req.expires_at - timezone.now()).total_seconds(), 3600, delta=60)

    def test_finalizar_cierra_el_acceso_y_queda_en_bitacora(self):
        req = access.request_access(self.pro, self.pet.public_code)
        access.decide(self.tutor, req.pk, approve=True)
        self.login(self.pro)
        r = self.client.post(reverse("portal:vet-finish", args=[self.pet.public_code]))
        self.assertRedirects(r, reverse("portal:vet-home"))
        req.refresh_from_db()
        self.assertEqual(req.status, AccessRequest.Status.FINISHED)
        self.assertIsNotNone(req.finished_at)
        self.assertEqual(req.effective_status, "FINISHED")
        self.assertTrue(AuditEvent.objects.filter(action=AuditEvent.Action.ACCESS_FINISHED, pet=self.pet).exists())
        # La ficha ya no se abre y el estado se ve como «Finalizada».
        r = self.client.get(reverse("portal:vet-record", args=[self.pet.public_code]))
        self.assertRedirects(r, reverse("portal:vet-home"))
        r = self.client.get(reverse("portal:vet-home"))
        self.assertContains(r, "Finalizada")
        self.assertContains(r, "Perro")  # especie visible aunque no haya acceso vigente
        self.assertNotContains(r, "Luna")  # el nombre solo se muestra con acceso vigente

    def test_finalizar_sin_acceso_vigente_no_hace_nada(self):
        self.login(self.pro)
        r = self.client.post(reverse("portal:vet-finish", args=[self.pet.public_code]), follow=True)
        self.assertContains(r, "No tienes una autorización vigente")
        self.assertFalse(AuditEvent.objects.filter(action=AuditEvent.Action.ACCESS_FINISHED).exists())

    def test_finalizar_solo_por_post(self):
        self.login(self.pro)
        self.assertEqual(self.client.get(reverse("portal:vet-finish", args=[self.pet.public_code])).status_code, 405)

    def test_estado_de_solicitudes_entrega_la_ficha_al_autorizar(self):
        req = access.request_access(self.pro, self.pet.public_code)
        self.login(self.pro)
        url = reverse("portal:vet-request-status") + f"?ids={req.pk},no-es-un-id"
        data = self.client.get(url).json()
        self.assertEqual(data["requests"], [{"id": str(req.pk), "status": "PENDING"}])
        access.decide(self.tutor, req.pk, approve=True)
        data = self.client.get(url).json()
        self.assertEqual(data["requests"][0]["status"], "APPROVED")
        self.assertEqual(data["requests"][0]["record_url"], reverse("portal:vet-record", args=[self.pet.public_code]))

    def test_estado_de_solicitudes_no_muestra_solicitudes_ajenas(self):
        other = User.objects.create_user("otro@pettech.test", DEFAULT_PASSWORD, full_name="Otro",
                                         role=User.Role.PROFESSIONAL)
        ProfessionalMembership.objects.create(professional=other, clinic=make_clinic("Otra"), is_verified=True)
        req = access.request_access(other, self.pet.public_code)
        self.login(self.pro)
        data = self.client.get(reverse("portal:vet-request-status") + f"?ids={req.pk}").json()
        self.assertEqual(data["requests"], [])

    def test_veterinaria_ve_finalizada_y_especie(self):
        req = access.request_access(self.pro, self.pet.public_code)
        access.decide(self.tutor, req.pk, approve=True)
        access.finish(self.pro, self.pet.public_code)
        self.login(self.clinic_user)
        r = self.client.get(reverse("portal:clinic-dashboard"))
        self.assertContains(r, "Finalizada")
        self.assertContains(r, "Perro")

    def test_la_app_ve_el_estado_finalizada(self):
        req = access.request_access(self.pro, self.pet.public_code)
        access.decide(self.tutor, req.pk, approve=True)
        access.finish(self.pro, self.pet.public_code)
        self.client.force_login(self.tutor)
        from rest_framework.test import APIClient
        api = APIClient()
        api.force_authenticate(self.tutor)
        r = api.get(reverse("access-requests"))
        body = r.json()
        items = body["results"] if isinstance(body, dict) and "results" in body else body
        self.assertEqual(items[0]["status"], "FINISHED")
        self.assertEqual(items[0]["status_label"], "Finalizada")


class PortalLookTests(PortalTestCase):
    def test_admin_sin_administracion_avanzada_ni_nota_demo(self):
        self.login(self.admin)
        r = self.client.get(reverse("portal:admin-dashboard"))
        self.assertNotContains(r, "Administración avanzada")
        self.assertNotContains(r, "[DEMO]")
        self.assertContains(r, 'data-theme="naranja"')  # naranja es el predeterminado
        self.assertContains(r, 'name="theme" value="gris"')

    def test_metricas_sin_apartado_calidad_y_acceso(self):
        self.login(self.clinic_user)
        r = self.client.get(reverse("portal:clinic-metrics"))
        self.assertEqual(r.status_code, 200)
        self.assertNotContains(r, "Calidad y acceso")


class ThemePerSessionTests(PortalTestCase):
    def test_tema_se_guarda_por_usuario_y_no_afecta_a_otros(self):
        from django.test import Client
        self.login(self.admin)
        r = self.client.post(reverse("portal:theme"), {"theme": "gris", "next": reverse("portal:admin-clinics")})
        self.assertRedirects(r, reverse("portal:admin-clinics"))
        self.assertContains(self.client.get(reverse("portal:admin-dashboard")), 'data-theme="gris"')
        # Otro usuario (otra sesión) sigue con el naranja predeterminado.
        other = Client()
        other.force_login(self.clinic_user)
        self.assertContains(other.get(reverse("portal:clinic-dashboard")), 'data-theme="naranja"')
        # Las páginas públicas siempre usan el naranja.
        self.assertContains(Client().get(reverse("portal:login")), 'data-theme="naranja"')
        # Al cerrar sesión y volver a ingresar, el usuario conserva su tema.
        self.client.post(reverse("portal:logout"))
        self.login(self.admin)
        self.assertContains(self.client.get(reverse("portal:admin-dashboard")), 'data-theme="gris"')
        self.admin.refresh_from_db()
        self.assertEqual(self.admin.ui_theme, "gris")

    def test_tema_invalido_o_redireccion_externa_se_ignoran(self):
        self.login(self.admin)
        r = self.client.post(reverse("portal:theme"), {"theme": "<script>", "next": "https://malicioso.example"})
        self.assertRedirects(r, reverse("portal:home"), fetch_redirect_response=False)
        self.assertContains(self.client.get(reverse("portal:admin-dashboard")), 'data-theme="naranja"')

    def test_tema_requiere_sesion(self):
        r = self.client.post(reverse("portal:theme"), {"theme": "gris"})
        self.assertEqual(r.status_code, 302)
        self.assertIn(reverse("portal:login"), r["Location"])
