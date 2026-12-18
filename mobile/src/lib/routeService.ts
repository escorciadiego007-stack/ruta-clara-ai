export type GeoPoint = { latitude: number; longitude: number };
export type RoadLeg = { distanceKm: number; durationMinutes: number };
export type TripRoute = {
  pickup: RoadLeg;
  passengerTrip: RoadLeg;
  totalDistanceKm: number;
  totalDurationMinutes: number;
  provider: 'OSRM';
  estimated: true;
};

type GeocodingResult = { lat: string; lon: string; display_name?: string };

const USER_AGENT = 'RutaClaraAI/1.0 (route distance estimate)';

/**
 * Geocodifica una dirección escrita y devuelve coordenadas.
 * Servicio piloto: Nominatim/OpenStreetMap. No usar para geocodificación masiva.
 */
async function geocode(address: string): Promise<GeoPoint> {
  const trimmed = address.trim();
  if (!trimmed) throw new Error('Escribe una dirección o barrio completo.');
  const url = 'https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&countrycodes=co&accept-language=es&q=' + encodeURIComponent(trimmed);
  const response = await fetch(url, { headers: { 'Accept': 'application/json', 'User-Agent': USER_AGENT } });
  if (!response.ok) throw new Error('No fue posible localizar la dirección en el mapa.');
  const results = await response.json() as GeocodingResult[];
  if (!results.length) throw new Error('No encontramos esa dirección. Añade barrio, ciudad o una dirección más precisa.');
  const latitude = Number(results[0].lat);
  const longitude = Number(results[0].lon);
  if (!Number.isFinite(latitude) || !Number.isFinite(longitude)) throw new Error('La ubicación encontrada no es válida.');
  return { latitude, longitude };
}

async function resolvePoint(value: string | GeoPoint): Promise<GeoPoint> {
  if (typeof value !== 'string') return value;
  const match = value.match(/^\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*$/);
  if (match) return { latitude: Number(match[1]), longitude: Number(match[2]) };
  return geocode(value);
}

async function roadLeg(from: GeoPoint, to: GeoPoint): Promise<RoadLeg> {
  const coordinates = `${from.longitude},${from.latitude};${to.longitude},${to.latitude}`;
  const url = 'https://router.project-osrm.org/route/v1/driving/' + coordinates + '?overview=false&alternatives=false&steps=false';
  const response = await fetch(url, { headers: { 'Accept': 'application/json' } });
  if (!response.ok) throw new Error('El servicio de rutas no respondió. Inténtalo de nuevo.');
  const data = await response.json() as { code?: string; routes?: Array<{ distance: number; duration: number }> };
  const route = data.routes?.[0];
  if (data.code !== 'Ok' || !route || !Number.isFinite(route.distance) || !Number.isFinite(route.duration)) {
    throw new Error('No se encontró una ruta por carretera entre esos puntos.');
  }
  return { distanceKm: route.distance / 1000, durationMinutes: route.duration / 60 };
}

/**
 * Calcula dos tramos independientes: conductor→recogida y recogida→destino.
 * Los resultados son estimaciones de ruta, no distancias confirmadas por inDrive.
 */
export async function calculateTripRoute(
  driverLocation: string | GeoPoint,
  pickupAddress: string,
  destinationAddress: string
): Promise<TripRoute> {
  const [driver, pickup, destination] = await Promise.all([
    resolvePoint(driverLocation),
    geocode(pickupAddress),
    geocode(destinationAddress)
  ]);
  const [pickupLeg, passengerTrip] = await Promise.all([
    roadLeg(driver, pickup),
    roadLeg(pickup, destination)
  ]);
  return {
    pickup: pickupLeg,
    passengerTrip,
    totalDistanceKm: pickupLeg.distanceKm + passengerTrip.distanceKm,
    totalDurationMinutes: pickupLeg.durationMinutes + passengerTrip.durationMinutes,
    provider: 'OSRM',
    estimated: true
  };
}
