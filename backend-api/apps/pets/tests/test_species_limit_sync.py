"""Diciembre: especie «Otro», máximo de mascotas por tutor y sincronización idempotente de registros sin conexión."""
import uuid

from django.test import override_settings
from django.urls import reverse

from apps.clinical_records.models import ClinicalEntry
from apps.core.tests.helpers import PetTechAPITestCase
from apps.pets.models import Pet

from .test_pets import LIST, pet_payload


class OtherSpeciesTests(PetTechAPITestCase):
    def setUp(self):
        super().setUp()
        self.tutor = self.make_user(email="tutora@pettech.test")
        self.authenticate(self.tutor)

    def test_otro_exige_indicar_el_animal(self):
        r = self.client.post(LIST, pet_payload(name="Pipo", species="OTHER"), format="json")
        self.assertEqual(r.status_code, 400)
        self.assertIn("species_other", r.json()["error"]["fields"])

    def test_otro_con_animal_se_guarda_y_se_muestra(self):
        r = self.client.post(LIST, pet_payload(name="Pipo", species="OTHER", species_other="  Hámster   ruso "),
                             format="json")
        self.assertEqual(r.status_code, 201, r.json())
        self.assertEqual(r.json()["species_other"], "hámster ruso")
        self.assertEqual(r.json()["species_label"], "Hámster ruso")

    def test_perro_ignora_texto_de_otra_especie(self):
        r = self.client.post(LIST, pet_payload(species="DOG", species_other="tortuga"), format="json")
        self.assertEqual(r.status_code, 201)
        self.assertEqual(r.json()["species_other"], "")
        self.assertEqual(r.json()["species_label"], "Perro")

    def test_otro_rechaza_caracteres_raros(self):
        r = self.client.post(LIST, pet_payload(species="OTHER", species_other="<script>"), format="json")
        self.assertEqual(r.status_code, 400)


class PetLimitTests(PetTechAPITestCase):
    def setUp(self):
        super().setUp()
        self.tutor = self.make_user(email="tutora@pettech.test")
        self.authenticate(self.tutor)

    def test_maximo_tres_mascotas_por_tutor(self):
        for name in ("Uno", "Dos", "Tres"):
            self.assertEqual(self.client.post(LIST, pet_payload(name=name), format="json").status_code, 201)
        r = self.client.post(LIST, pet_payload(name="Cuatro"), format="json")
        self.assertEqual(r.status_code, 400)
        self.assertIn("hasta 3 mascotas", str(r.json()))
        self.assertEqual(Pet.objects.filter(owner=self.tutor).count(), 3)

    def test_el_limite_es_por_tutor(self):
        other = self.make_user(email="otro@pettech.test")
        for i in range(3):
            Pet.objects.create(owner=other, name=f"M{i}", species=Pet.Species.CAT)
        self.assertEqual(self.client.post(LIST, pet_payload(), format="json").status_code, 201)

    @override_settings(PETTECH_MAX_PETS_PER_TUTOR=1)
    def test_limite_configurable(self):
        self.assertEqual(self.client.post(LIST, pet_payload(name="Uno"), format="json").status_code, 201)
        self.assertEqual(self.client.post(LIST, pet_payload(name="Dos"), format="json").status_code, 400)


class OfflineSyncTests(PetTechAPITestCase):
    def setUp(self):
        super().setUp()
        self.tutor = self.make_user(email="tutora@pettech.test")
        self.authenticate(self.tutor)
        self.pet = Pet.objects.create(owner=self.tutor, name="Luna", species=Pet.Species.DOG)
        self.url = reverse("owner-entry-create", args=[self.pet.pk])
        self.payload = {"entry_type": "WEIGHT", "title": "Peso", "occurred_on": "2026-11-30", "weight_kg": "12.5"}

    def test_reenvio_con_la_misma_referencia_no_duplica(self):
        ref = str(uuid.uuid4())
        r1 = self.client.post(self.url, {**self.payload, "client_ref": ref}, format="json")
        r2 = self.client.post(self.url, {**self.payload, "client_ref": ref}, format="json")
        self.assertEqual(r1.status_code, 201, r1.json())
        self.assertEqual(r2.status_code, 200)
        self.assertEqual(r1.json()["id"], r2.json()["id"])
        self.assertEqual(ClinicalEntry.objects.filter(pet=self.pet).count(), 1)

    def test_sin_referencia_sigue_funcionando_igual(self):
        self.client.post(self.url, self.payload, format="json")
        self.client.post(self.url, self.payload, format="json")
        self.assertEqual(ClinicalEntry.objects.filter(pet=self.pet).count(), 2)

    def test_referencia_invalida(self):
        r = self.client.post(self.url, {**self.payload, "client_ref": "no-es-uuid"}, format="json")
        self.assertEqual(r.status_code, 400)

    def test_referencia_de_otra_mascota_no_choca(self):
        ref = str(uuid.uuid4())
        other = Pet.objects.create(owner=self.tutor, name="Michi", species=Pet.Species.CAT)
        self.client.post(self.url, {**self.payload, "client_ref": ref}, format="json")
        r = self.client.post(reverse("owner-entry-create", args=[other.pk]), {**self.payload, "client_ref": ref},
                             format="json")
        self.assertEqual(r.status_code, 201)
