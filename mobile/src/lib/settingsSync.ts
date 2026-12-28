import { DriverSettings } from './types';

export type AutomationConfig = {
  enabled: boolean;
  pricePerKm: number;
  minimumFare: number;
  targetNetPerHour: number;
  maxPickupDistanceKm: number;
};

export type AutomationConfigBridge = {
  setAutomationConfig(config: AutomationConfig & {
    minimumPerKm: number;
    fuelPrice: number;
    kmPerLiter: number;
    maintenancePerKm: number;
    otherCostPerKm: number;
  }): Promise<boolean>;
  getAutomationConfig(): Promise<AutomationConfig>;
};

/**
 * Persiste la configuración en Android y verifica la lectura de retorno.
 * DE consume estos mismos valores desde SharedPreferences al analizar cada oferta.
 */
export async function syncSettingsToDE(
  bridge: AutomationConfigBridge,
  settings: DriverSettings,
  enabled: boolean
): Promise<AutomationConfig> {
  const expected: AutomationConfig = {
    enabled,
    pricePerKm: settings.pricePerKm,
    minimumFare: settings.minimumFare,
    targetNetPerHour: settings.targetNetPerHour,
    maxPickupDistanceKm: settings.maxPickupDistanceKm
  };

  const saved = await bridge.setAutomationConfig({
    ...expected,
    minimumPerKm: settings.pricePerKm,
    fuelPrice: 0,
    kmPerLiter: 0,
    maintenancePerKm: 0,
    otherCostPerKm: 0
  });
  if (saved !== true) throw new Error('Android no confirmó el guardado de los ajustes.');

  const actual = await bridge.getAutomationConfig();
  const keys: (keyof AutomationConfig)[] = [
    'enabled', 'pricePerKm', 'minimumFare', 'targetNetPerHour', 'maxPickupDistanceKm'
  ];
  const mismatch = keys.filter(key =>
    typeof actual?.[key] !== (key === 'enabled' ? 'boolean' : 'number') ||
    (key === 'enabled'
      ? actual[key] !== expected[key]
      : !Number.isFinite(Number(actual[key])) ||
        Math.abs(Number(actual[key]) - Number(expected[key])) > 0.01)
  );
  if (mismatch.length) {
    throw new Error('DE no confirmó estos ajustes: ' + mismatch.join(', '));
  }
  return actual;
}
