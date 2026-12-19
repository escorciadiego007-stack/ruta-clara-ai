export type Decision = 'ACEPTAR' | 'RECHAZAR' | 'REVISAR';
export type Offer = {
  id: string; origin: string; destination: string; km: number; minutes: number;
  fare: number; platform: string; createdAt: string; decision: Decision;
  grossPerKm: number; estimatedNet: number; netPerKm: number; reason: string;
};
export type DriverSettings = {
  minimumPerKm: number; fuelPrice: number; kmPerLiter: number;
  maintenancePerKm: number; otherCostPerKm: number; targetNetPerHour: number; maxPickupDistanceKm: number;
  priorityOfferCount: number;
};
export const DEFAULT_SETTINGS: DriverSettings = {
  minimumPerKm: 2500, fuelPrice: 0, kmPerLiter: 0,
  maintenancePerKm: 0, otherCostPerKm: 0, targetNetPerHour: 18000, maxPickupDistanceKm: 50,
  priorityOfferCount: 3
};
