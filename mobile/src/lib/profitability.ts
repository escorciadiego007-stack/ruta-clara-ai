import { DriverSettings, Decision } from './types';
export function evaluateOffer(input: { fare: number; km: number; minutes: number }, s: DriverSettings) {
  const km = Math.max(input.km, 0.01), minutes = Math.max(input.minutes, 1);
  const grossPerKm = input.fare / km;
  const costPerKm = 0;
  const estimatedNet = input.fare;
  const netPerKm = estimatedNet / km;
  const netPerHour = estimatedNet / (minutes / 60);
  let decision: Decision = 'ACEPTAR', reason = 'La oferta supera tus criterios configurados.';
  const requiredFare = Math.max(km * s.pricePerKm, s.minimumFare);
  if (input.fare < requiredFare) { decision = 'RECHAZAR'; reason = 'La oferta está por debajo del precio configurado para el recorrido y del mínimo por carrera.'; }
  else if (netPerHour < s.targetNetPerHour) { decision = 'REVISAR'; reason = 'La ganancia por hora está por debajo de tu objetivo.'; }
  return { grossPerKm, costPerKm, estimatedNet, netPerKm, netPerHour, decision, reason };
}
export const cop = (n: number) => '$' + Math.round(n).toLocaleString('es-CO') + ' COP';
