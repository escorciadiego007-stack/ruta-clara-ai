export type Decision = 'ACEPTAR' | 'RECHAZAR' | 'REVISAR';
export type Offer = {
  id: string; origin: string; destination: string; km: number; minutes: number;
  fare: number; platform: string; createdAt: string; decision: Decision;
  grossPerKm: number; estimatedNet: number; netPerKm: number; reason: string;
};
export type DriverSettings = {
  /** Tarifa objetivo editable por el conductor, en COP por km de recorrido con pasajero. */
  pricePerKm: number;
  /** Campo heredado, ya no se muestra ni interviene en el cálculo. */
  minimumFare: number;
  /** Compatibilidad de lectura con configuraciones anteriores. */
  minimumPerKm: number;
  fuelPrice: number; kmPerLiter: number;
  maintenancePerKm: number; otherCostPerKm: number; targetNetPerHour: number; maxPickupDistanceKm: number;
};
export const DEFAULT_SETTINGS: DriverSettings = {
  pricePerKm: 2500, minimumFare: 4000, minimumPerKm: 2500,
  fuelPrice: 0, kmPerLiter: 0, maintenancePerKm: 0, otherCostPerKm: 0,
  targetNetPerHour: 18000, maxPickupDistanceKm: 50
};
