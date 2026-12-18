export type Decision = 'ACEPTAR' | 'RECHAZAR' | 'REVISAR';
export type Offer = {
  id: string; origin: string; destination: string; km: number; minutes: number;
  fare: number; platform: string; createdAt: string; decision: Decision;
  grossPerKm: number; estimatedNet: number; netPerKm: number; reason: string;
};
export type DriverSettings = {
  minimumPerKm: number; fuelPrice: number; kmPerLiter: number;
  maintenancePerKm: number; otherCostPerKm: number; targetNetPerHour: number; maxPickupDistanceKm: number;
};
export const DEFAULT_SETTINGS: DriverSettings = {
  minimumPerKm: 2500, fuelPrice: 15000, kmPerLiter: 35,
  maintenancePerKm: 350, otherCostPerKm: 100, targetNetPerHour: 18000, maxPickupDistanceKm: 5
};
