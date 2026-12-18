import { DriverSettings, Decision } from './types';

export function evaluateOffer(input: { fare: number; km: number; minutes: number; pickupKm?: number }, s: DriverSettings) {
  const tripKm = Math.max(input.km, 0.01);
  const pickupKm = Math.max(input.pickupKm ?? 0, 0);
  const totalKm = tripKm + pickupKm;
  const minutes = Math.max(input.minutes, 1);
  const grossPerKm = input.fare / totalKm;
  const fuelPerKm = s.fuelPrice / Math.max(s.kmPerLiter, 0.1);
  const costPerKm = fuelPerKm + s.maintenancePerKm + s.otherCostPerKm;
  const estimatedNet = input.fare - costPerKm * totalKm;
  const netPerKm = estimatedNet / totalKm;
  const netPerHour = estimatedNet / (minutes / 60);
  let decision: Decision = 'ACEPTAR';
  let reason = 'La oferta supera tus criterios configurados.';
  if (pickupKm > s.maxPickupDistanceKm) {
    decision = 'RECHAZAR';
    reason = 'La distancia de recogida supera tu máximo configurado.';
  } else if (grossPerKm < s.minimumPerKm) {
    decision = 'RECHAZAR';
    reason = 'El ingreso por kilómetro total está por debajo de tu mínimo.';
  } else if (estimatedNet <= 0) {
    decision = 'RECHAZAR';
    reason = 'Los costos estimados consumen el valor del viaje.';
  } else if (netPerHour < s.targetNetPerHour) {
    decision = 'REVISAR';
    reason = 'La ganancia por hora está por debajo de tu objetivo.';
  }
  return { tripKm, pickupKm, totalKm, grossPerKm, costPerKm, estimatedNet, netPerKm, netPerHour, decision, reason };
}

export const cop = (n: number) => '$' + Math.round(n).toLocaleString('es-CO') + ' COP';
