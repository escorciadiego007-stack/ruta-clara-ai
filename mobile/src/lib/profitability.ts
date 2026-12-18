import { DriverSettings, Decision } from './types';
export function evaluateOffer(input: { fare: number; km: number; minutes: number; pickupKm?: number | null }, s: DriverSettings) {
  const km = Math.max(input.km, 0.01), minutes = Math.max(input.minutes, 1);
  const grossPerKm = input.fare / km;
  const fuelPerKm = s.fuelPrice / Math.max(s.kmPerLiter, 0.1);
  const costPerKm = fuelPerKm + s.maintenancePerKm + s.otherCostPerKm;
  const estimatedNet = input.fare - costPerKm * km;
  const netPerKm = estimatedNet / km;
  const netPerHour = estimatedNet / (minutes / 60);
  let decision: Decision = 'ACEPTAR', reason = 'La oferta supera tus criterios configurados.';
  if (input.pickupKm != null && Number.isFinite(input.pickupKm) && input.pickupKm > s.maxPickupKm) {
    decision = 'RECHAZAR'; reason = 'La recogida está a ' + input.pickupKm + ' km y supera tu máximo de ' + s.maxPickupKm + ' km.';
  }
  if (decision === 'RECHAZAR') { /* Se conserva el rechazo por recogida demasiado lejana. */ }
  else if (grossPerKm < s.minimumPerKm) { decision = 'RECHAZAR'; reason = 'El ingreso por kilómetro está por debajo de tu mínimo.'; }
  else if (estimatedNet <= 0) { decision = 'RECHAZAR'; reason = 'Los costos estimados consumen el valor del viaje.'; }
  else if (netPerHour < s.targetNetPerHour) { decision = 'REVISAR'; reason = 'La ganancia por hora está por debajo de tu objetivo.'; }
  return { grossPerKm, costPerKm, estimatedNet, netPerKm, netPerHour, decision, reason };
}
export const cop = (n: number) => '$' + Math.round(n).toLocaleString('es-CO') + ' COP';
