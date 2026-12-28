import { DriverSettings, Decision } from './types';
export function evaluateOffer(input: { fare: number; km: number; minutes: number }, s: DriverSettings) {
  const km = Math.max(input.km, 0.01), minutes = Math.max(input.minutes, 1);
  const grossPerKm = input.fare / km;
  const costPerKm = 0;
  const estimatedNet = input.fare;
  const netPerKm = estimatedNet / km;
  const netPerHour = estimatedNet / (minutes / 60);
  let decision: Decision = 'ACEPTAR', reason = 'La oferta alcanza el ingreso bruto mínimo configurado por kilómetro.';
  const requiredFare = km * s.pricePerKm;
  if (input.fare < requiredFare) { decision = 'RECHAZAR'; reason = 'La oferta está por debajo del ingreso bruto mínimo calculado: kilómetros del recorrido por valor mínimo por kilómetro.'; }
  return { grossPerKm, costPerKm, estimatedNet, netPerKm, netPerHour, decision, reason };
}
export const cop = (n: number) => '$' + Math.round(n).toLocaleString('es-CO') + ' COP';
