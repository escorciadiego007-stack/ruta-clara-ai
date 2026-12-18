import React, { useEffect, useMemo, useRef, useState } from 'react';
import * as Speech from 'expo-speech';
import { Alert, AppState, PermissionsAndroid, Platform, ScrollView, Switch, Text, TouchableOpacity, View, Image } from 'react-native';
import { requireNativeModule } from 'expo-modules-core';
import { Card, Label, Btn, Field, C } from '../src/components/UI';
import { DriverSettings, Offer, DEFAULT_SETTINGS } from '../src/lib/types';
import { evaluateOffer, cop } from '../src/lib/profitability';
import { loadSettings, saveSettings, loadOffers, saveOffers } from '../src/lib/storage';
import { calculateTripRoute, TripRoute } from '../src/lib/routeService';

type Tab = 'INICIO' | 'ANALIZAR' | 'HISTORIAL' | 'AJUSTES' | 'ANDROID';
type Mode = 'ASISTIDO' | 'AUTOMÁTICO';
type AndroidPermissions = { notifications:boolean; notificationListener:boolean; overlay:boolean; accessibility:boolean; location:boolean };
type CapturedNotice = { packageName:string; title:string; text:string; receivedAt:number };
type ParsedNotice = { fare:number|null; km:number|null; minutes:number|null; pickupKm:number|null; platform:string; raw:string };
function parseCapturedNotice(n:CapturedNotice):ParsedNotice {
 const raw=(n.title+' '+n.text).replace(/\u00a0/g,' ');
 const platform=n.packageName==='sinet.startup.inDriver'?'inDrive':'Plataforma no compatible';
 const money=raw.match(/(?:\$\s*|COP\s*)(\d{1,3}(?:[. ,]\d{3})+|\d{4,})|((?:\d{1,3}(?:[. ,]\d{3})+|\d{4,}))\s*(?:COP|pesos)/i);
 const distance=raw.match(/(\d+(?:[.,]\d+)?)\s*(?:km|kil[oó]metros?)\b/i);
 const duration=raw.match(/(\d{1,3})\s*(?:min|minutos?)\b/i);
 const pickup=raw.match(/(?:recogida|recoger|distancia al conductor|hasta el conductor)[^0-9]{0,30}(\d+(?:[.,]\d+)?)\s*(?:km|kil[oó]metros?)/i)||raw.match(/(\d+(?:[.,]\d+)?)\s*(?:km|kil[oó]metros?)[^.!?]{0,30}(?:recogida|recoger|conductor)/i);
 const fare=money?Number((money[1]||money[2]).replace(/[. ,]/g,'')):null;
 const km=distance?Number(distance[1].replace(',','.')):null;
 const minutes=duration?Number(duration[1]):null;
 const pickupKm=pickup?Number((pickup[1]||pickup[2]).replace(',','.')):null;
 return {fare:Number.isFinite(fare as number)?fare:null,km:Number.isFinite(km as number)?km:null,minutes:Number.isFinite(minutes as number)?minutes:null,pickupKm:Number.isFinite(pickupKm as number)?pickupKm:null,platform,raw};
}
const RutaClaraAndroid = Platform.OS === 'android' ? requireNativeModule<any>('RutaClaraAndroid') : null;
export default function Home() {
 const [tab,setTab]=useState<Tab>('INICIO'),[mode,setMode]=useState<Mode>('ASISTIDO');
 const [voiceActive,setVoiceActive]=useState(false),[driverName,setDriverName]=useState('');
 const permissionFlowActive=useRef(false);
 const [androidPermissions,setAndroidPermissions]=useState<AndroidPermissions>({notifications:false,notificationListener:false,overlay:false,accessibility:false,location:false});
 const [capturedNotices,setCapturedNotices]=useState<CapturedNotice[]>([]);
 const [androidLoading,setAndroidLoading]=useState(false);
 const [copilotActive,setCopilotActive]=useState(false),[copilotPaused,setCopilotPaused]=useState(false),[automaticExecution,setAutomaticExecution]=useState(false);
 const [screenPreview,setScreenPreview]=useState('');
 const [settings,setSettings]=useState<DriverSettings>(DEFAULT_SETTINGS),[offers,setOffers]=useState<Offer[]>([]);
 const [fare,setFare]=useState('18000'),[km,setKm]=useState('6.5'),[minutes,setMinutes]=useState('22'),[pickupKm,setPickupKm]=useState('1.0'),[platform,setPlatform]=useState('inDrive');
 const [origin,setOrigin]=useState('Punto de recogida'),[destination,setDestination]=useState('Destino del viaje');
 const [routePickup,setRoutePickup]=useState(''),[routeDestination,setRouteDestination]=useState(''),[routeLoading,setRouteLoading]=useState(false),[routeEstimate,setRouteEstimate]=useState<TripRoute|null>(null);
 useEffect(()=>{(async()=>{setSettings(await loadSettings());setOffers(await loadOffers());if(RutaClaraAndroid){try{setDriverName(await RutaClaraAndroid.getDriverName()||'');}catch(_){}}})();},[]);
 // El copiloto solo se inicia cuando el conductor pulsa ACTIVAR.


 async function refreshAndroid(){
  if(Platform.OS!=='android'||!RutaClaraAndroid)return;
  try{
   const [p,n,s]=await Promise.all([RutaClaraAndroid.getPermissionStatus(),RutaClaraAndroid.getCapturedNotifications(),RutaClaraAndroid.getCopilotStatus()]);
   setAndroidPermissions(p);setCapturedNotices(n);
   setCopilotActive(!!s.active);setCopilotPaused(!!s.paused);setScreenPreview('');
   try{setDriverName(await RutaClaraAndroid.getDriverName()||'');}catch(_){}
  }catch(e){Alert.alert('Conexión Android','No fue posible consultar los permisos en este dispositivo.');}
 }
 async function requestLocation(){
  if(Platform.OS!=='android'||!RutaClaraAndroid)return;
  try{
   const granted=await PermissionsAndroid.requestMultiple([PermissionsAndroid.PERMISSIONS.ACCESS_COARSE_LOCATION,PermissionsAndroid.PERMISSIONS.ACCESS_FINE_LOCATION]);
   const ok=granted[PermissionsAndroid.PERMISSIONS.ACCESS_COARSE_LOCATION]===PermissionsAndroid.RESULTS.GRANTED||granted[PermissionsAndroid.PERMISSIONS.ACCESS_FINE_LOCATION]===PermissionsAndroid.RESULTS.GRANTED;
   await refreshAndroid();
   if(!ok){Alert.alert('Ubicación no autorizada','Puedes conceder el permiso cuando quieras desde los ajustes de Android.');return;}
   const point=await RutaClaraAndroid.getCurrentLocation();
   setOrigin('Mi ubicación ('+Number(point.latitude).toFixed(5)+', '+Number(point.longitude).toFixed(5)+')');
   Alert.alert('Ubicación obtenida','RUTA CLARA AI usó tu ubicación mientras la aplicación está abierta para completar el origen del viaje.');
  }catch(e){Alert.alert('Ubicación','No fue posible obtener una ubicación reciente. Comprueba que el GPS esté activado y vuelve a intentarlo.');}
 }
 async function calculateOfferRoute(){
  if(Platform.OS!=='android'||!RutaClaraAndroid){Alert.alert('Rutas','El cálculo de rutas está disponible en Android.');return;}
  if(!routePickup.trim()||!routeDestination.trim()){Alert.alert('Faltan direcciones','Escribe la dirección o barrio de recogida y el destino.');return;}
  setRouteLoading(true);
  try{
   const permission=await RutaClaraAndroid.getPermissionStatus();
   if(!permission.location){Alert.alert('Ubicación necesaria','Autoriza la ubicación del conductor desde la pestaña Android para calcular la distancia hasta la recogida.');return;}
   const point=await RutaClaraAndroid.getCurrentLocation();
   const estimate=await calculateTripRoute({latitude:Number(point.latitude),longitude:Number(point.longitude)},routePickup,routeDestination);
   setRouteEstimate(estimate);
   setPickupKm(estimate.pickup.distanceKm.toFixed(1));
   setKm(estimate.totalDistanceKm.toFixed(1));
   setMinutes(String(Math.max(1,Math.round(estimate.totalDurationMinutes))));
   Alert.alert('Ruta calculada','Recogida: '+estimate.pickup.distanceKm.toFixed(1)+' km. Viaje: '+estimate.passengerTrip.distanceKm.toFixed(1)+' km. Total: '+estimate.totalDistanceKm.toFixed(1)+' km. Son estimaciones por carretera.');
  }catch(e){Alert.alert('No se pudo calcular la ruta',e instanceof Error?e.message:'Comprueba las direcciones y tu conexión.');}
  finally{setRouteLoading(false);}
 }
 async function requestNotifications(){
  if(Platform.OS!=='android')return;
  if(Number(Platform.Version)>=33){
   const result=await PermissionsAndroid.request(PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS);
   Alert.alert('Notificaciones',result===PermissionsAndroid.RESULTS.GRANTED?'Permiso concedido.':'El permiso no fue concedido.');
  }
  await refreshAndroid();
 }
 function promptNextSpecialPermission(p:AndroidPermissions){
  const next=!p.accessibility?'accessibility':!p.overlay?'overlay':!p.notificationListener?'listener':null;
  if(!next){
   permissionFlowActive.current=false;
   Alert.alert('Permisos configurados','Los tres accesos especiales están autorizados: lectura de pantalla, ventana flotante y acceso a notificaciones. Ya puedes activar el copiloto.');
   return;
  }
  const config={
   accessibility:{title:'1 de 3 · Lectura de pantalla',message:'Activa RUTA CLARA AI en Servicios instalados o descargados dentro de Accesibilidad. Entra al servicio, activa el interruptor y confirma el aviso de Android.',button:'ABRIR ACCESIBILIDAD'},
   overlay:{title:'2 de 3 · Ventana flotante',message:'En los ajustes de Android, busca RUTA CLARA AI y activa “Permitir mostrar sobre otras aplicaciones”.',button:'ABRIR VENTANA FLOTANTE'},
   listener:{title:'3 de 3 · Acceso a notificaciones',message:'Autoriza RUTA CLARA AI en el acceso especial a notificaciones. Este acceso complementa la lectura de pantalla.',button:'ABRIR ACCESO A NOTIFICACIONES'}
  }[next];
  Alert.alert(config.title,config.message,[{text:config.button,onPress:()=>void openAndroidSetting(next)},{text:'Continuar después',style:'cancel',onPress:()=>{permissionFlowActive.current=false;}}]);
 }
 async function requestAllNecessaryPermissions(){
  if(Platform.OS!=='android'||!RutaClaraAndroid)return;
  setAndroidLoading(true);
  permissionFlowActive.current=true;
  try{
   // El asistente guía únicamente los tres accesos especiales. Las notificaciones
   // normales y la ubicación se solicitan desde sus botones independientes.
   const p:AndroidPermissions=await RutaClaraAndroid.getPermissionStatus();
   setAndroidPermissions(p);
   promptNextSpecialPermission(p);
  }catch(e){
   permissionFlowActive.current=false;
   Alert.alert('Permisos de Android','No fue posible consultar los permisos. Comprueba que la aplicación esté actualizada e inténtalo de nuevo.');
  }finally{setAndroidLoading(false);}
 }
 async function openAndroidSetting(kind:'listener'|'overlay'|'accessibility'){
  if(!RutaClaraAndroid)return;
  try{
   if(kind==='listener')await RutaClaraAndroid.openNotificationListenerSettings();
   if(kind==='overlay')await RutaClaraAndroid.openOverlaySettings();
   if(kind==='accessibility')await RutaClaraAndroid.openAccessibilitySettings();
  }catch(e){Alert.alert('No se pudo abrir Ajustes','Abre este permiso desde los ajustes de Android.');}
 }
 async function refreshNotices(){
  setAndroidLoading(true);await refreshAndroid();setAndroidLoading(false);
 }
 async function saveAutomationConfig(enabled:boolean){
  if(!RutaClaraAndroid)return;
  await RutaClaraAndroid.setAutomationConfig({
   enabled:enabled&&mode==='AUTOMÁTICO',
   minimumPerKm:settings.minimumPerKm,
   fuelPrice:settings.fuelPrice,
   kmPerLiter:settings.kmPerLiter,
   maintenancePerKm:settings.maintenancePerKm,
   otherCostPerKm:settings.otherCostPerKm,
   targetNetPerHour:settings.targetNetPerHour,
   maxPickupKm:settings.maxPickupKm
  });
 }
 useEffect(()=>{
  if(!RutaClaraAndroid)return;
  void RutaClaraAndroid.setAutomationConfig({
   enabled:automaticExecution&&mode==='AUTOMÁTICO',
   minimumPerKm:settings.minimumPerKm,
   fuelPrice:settings.fuelPrice,
   kmPerLiter:settings.kmPerLiter,
   maintenancePerKm:settings.maintenancePerKm,
   otherCostPerKm:settings.otherCostPerKm,
   targetNetPerHour:settings.targetNetPerHour,
   maxPickupKm:settings.maxPickupKm
  }).catch(()=>{});
 },[mode,automaticExecution,settings]);
 async function activateCopilot(){
  if(!RutaClaraAndroid)return;
  try{await saveAutomationConfig(automaticExecution);await RutaClaraAndroid.activateCopilot();await refreshAndroid();Alert.alert('RUTA CLARA AI activada','El flotante permanecerá disponible al salir de esta aplicación y leerá ofertas en las aplicaciones de conducción autorizadas.');}
  catch(e){Alert.alert('No se pudo activar',String(e));await refreshAndroid();}
 }
 async function pauseCopilot(){
  if(!RutaClaraAndroid)return;
  try{await RutaClaraAndroid.pauseCopilot();await refreshAndroid();}
  catch(e){Alert.alert('No se pudo pausar',String(e));}
 }
 async function resumeCopilot(){
  if(!RutaClaraAndroid)return;
  try{await RutaClaraAndroid.resumeCopilot();await refreshAndroid();}
  catch(e){Alert.alert('No se pudo reanudar',String(e));}
 }
 async function deactivateCopilot(){
  if(!RutaClaraAndroid)return;
  try{await RutaClaraAndroid.deactivateCopilot();await refreshAndroid();Alert.alert('Copiloto desactivado','La lectura de pantalla y el flotante se han detenido.');}
  catch(e){Alert.alert('No se pudo desactivar',String(e));}
 }
 useEffect(()=>{
  if(tab==='ANDROID')void refreshAndroid();
 },[tab]);
 useEffect(()=>{
  const sub=AppState.addEventListener('change',state=>{
   if(state!=='active')return;
   void (async()=>{
    await refreshAndroid();
    if(permissionFlowActive.current&&RutaClaraAndroid){
     try{
      const p:AndroidPermissions=await RutaClaraAndroid.getPermissionStatus();
      setAndroidPermissions(p);
      promptNextSpecialPermission(p);
     }catch(_){}
    }
   })();
  });
  return ()=>sub.remove();
 },[tab]);
 const result=useMemo(()=>evaluateOffer({fare:Number(fare)||0,km:Number(km)||0.01,minutes:Number(minutes)||1,pickupKm:pickupKm.trim()===''?null:Number(pickupKm)},settings),[fare,km,minutes,settings]);
 const today=offers.filter(o=>new Date(o.createdAt).toDateString()===new Date().toDateString());
 const net=today.filter(o=>o.decision==='ACEPTAR'&&!o.reason.startsWith('SIMULACIÓN:')).reduce((a,o)=>a+o.estimatedNet,0);
 function toggleVoice(){
  if(voiceActive){Speech.stop();setVoiceActive(false);return;}
  setVoiceActive(true);
  Speech.speak('RUTA CLARA AI activado. Estoy listo para analizar tus viajes',{language:'es-CO',rate:1.05});
 }
 async function persistOffer(item: Offer){
  const next=[item,...offers];setOffers(next);await saveOffers(next);
  Alert.alert('Decisión guardada',item.decision+'\\n'+item.reason+'\\nGanancia neta estimada: '+cop(item.estimatedNet));
 }
 async function analyze(){
  const f=Number(fare),k=Number(km),m=Number(minutes);
  if(fare.trim()===''||km.trim()===''||minutes.trim()===''||!Number.isFinite(f)||!Number.isFinite(k)||!Number.isFinite(m)||f<0||k<=0||m<=0){Alert.alert('Revisa los datos','Ingresa un pago válido y valores positivos para kilómetros y minutos.');return;}
  const r=evaluateOffer({fare:f,km:k,minutes:m,pickupKm:pickupKm.trim()===''?null:Number(pickupKm)},settings);
  const base:Offer={id:Date.now().toString(),origin,destination,km:k,minutes:m,fare:f,platform,createdAt:new Date().toISOString(),decision:r.decision,grossPerKm:r.grossPerKm,estimatedNet:r.estimatedNet,netPerKm:r.netPerKm,reason:r.reason};
  if(mode==='AUTOMÁTICO'){
   await persistOffer({...base,reason:'SIMULACIÓN: '+r.reason+' No se acepta ni rechaza ningún viaje real.'});
  } else {
   Alert.alert('Recomendación: '+r.decision, r.reason+'\\nNeto estimado: '+cop(r.estimatedNet)+'\\n\\nLa decisión final es tuya.',[
    {text:'Yo acepto',onPress:()=>{void persistOffer({...base,decision:'ACEPTAR',reason:'Decisión confirmada por el conductor. Recomendación: '+r.decision+'.'});}},
    {text:'Yo rechazo',style:'destructive',onPress:()=>{void persistOffer({...base,decision:'RECHAZAR',reason:'Decisión confirmada por el conductor. Recomendación: '+r.decision+'.'});}},
    {text:'Solo revisar',onPress:()=>{void persistOffer({...base,decision:'REVISAR',reason:'Oferta guardada para revisión del conductor. Recomendación: '+r.decision+'.'});}},
   ]);
  }
 }
 async function update<K extends keyof DriverSettings>(key:K,value:string){const next={...settings,[key]:Number(value)||0};setSettings(next);await saveSettings(next);}
 const tabs:Tab[]=['INICIO','ANALIZAR','HISTORIAL','AJUSTES','ANDROID'];
 return <View style={{flex:1,backgroundColor:C.bg}}>
  <View style={{paddingHorizontal:20,paddingTop:20,paddingBottom:12,flexDirection:'row',alignItems:'center'}}><Image source={require('../assets/ruta-clara-mascot.webp')} style={{width:54,height:54,borderRadius:14,marginRight:12}}/><View><Text style={{color:C.green,fontSize:11,fontWeight:'900',letterSpacing:2}}>COPILOTO DEL CONDUCTOR</Text><Text style={{color:C.text,fontSize:25,fontWeight:'900'}}>RUTA CLARA AI</Text></View></View>
  <ScrollView contentContainerStyle={{paddingHorizontal:18,paddingBottom:24}}>
   {tab==='INICIO'&&<><Text style={{color:C.muted,marginBottom:14}}>Tu jornada, bajo control.</Text>
    <Card><Label>ASISTENTE DE VOZ</Label><Btn title={voiceActive?'DESACTIVAR ASISTENTE':'ACTIVAR ASISTENTE DE VOZ'} onPress={toggleVoice}/><Text style={{color:C.muted,fontSize:12,marginTop:8}}>{voiceActive?'Asistente activado. Puedes detenerlo cuando quieras.':'Al activarlo, RUTA CLARA AI confirma que está listo para analizar tus viajes.'}</Text></Card>
    <Card><Label>GANANCIA NETA ESTIMADA HOY</Label><Text style={{color:C.green,fontSize:32,fontWeight:'900'}}>{cop(net)}</Text><Text style={{color:C.muted,fontSize:12}}>Basada en los análisis guardados; no son datos de las plataformas.</Text></Card>
    <View style={{flexDirection:'row',gap:10}}><Card style={{flex:1}}><Label>OFERTAS</Label><Text style={{color:C.text,fontSize:25,fontWeight:'900'}}>{today.length}</Text></Card><Card style={{flex:1}}><Label>ACEPTABLES</Label><Text style={{color:C.green,fontSize:25,fontWeight:'900'}}>{today.filter(o=>o.decision==='ACEPTAR').length}</Text></Card></View>
    <Card><Label>MODO DE FUNCIONAMIENTO</Label><View style={{flexDirection:'row',gap:8}}>{(['ASISTIDO','AUTOMÁTICO'] as Mode[]).map(m=><TouchableOpacity key={m} onPress={()=>setMode(m)} style={{flex:1,padding:12,borderRadius:12,backgroundColor:mode===m?'#16442f':C.panel2,borderWidth:1,borderColor:mode===m?C.green:C.line}}><Text style={{color:mode===m?C.green:C.text,textAlign:'center',fontWeight:'900',fontSize:12}}>{m}</Text></TouchableOpacity>)}</View><Text style={{color:C.muted,marginTop:10,fontSize:12}}>{mode==='ASISTIDO'?'Te recomienda; tú decides si aceptas o rechazas.':'Puede ejecutar acciones configuradas sobre ofertas detectadas. Pruébalo primero con el vehículo detenido y verifica cada resultado.'}</Text><View style={{flexDirection:'row',alignItems:'center',justifyContent:'space-between',marginTop:12}}><View style={{flex:1,paddingRight:10}}><Text style={{color:C.text,fontWeight:'900',fontSize:12}}>PERMITIR ACCIONES AUTOMÁTICAS</Text><Text style={{color:C.muted,fontSize:11,marginTop:4}}>Activa esta opción para permitir que el copiloto ejecute las acciones configuradas cuando esté en modo automático.</Text></View><Switch value={automaticExecution} onValueChange={async value=>{setAutomaticExecution(value);try{await saveAutomationConfig(value);}catch(e){Alert.alert('Configuración automática','No se pudieron guardar las reglas en Android.');}}} trackColor={{false:C.line,true:C.green}} thumbColor={automaticExecution?C.text:'#B8C2CC'}/></View></Card>
    <Btn title="ANÁLISIS MANUAL DE PRUEBA" onPress={()=>setTab('ANALIZAR')}/><Btn title="CONFIGURAR Y ACTIVAR COPILOTO" onPress={()=>setTab('ANDROID')}/>
   </>}
   {tab==='ANALIZAR'&&<><Text style={{color:C.text,fontSize:21,fontWeight:'900',marginBottom:6}}>Análisis manual de prueba</Text><Text style={{color:C.amber,fontSize:12,marginBottom:12}}>Esta pantalla no busca viajes ni lee ofertas reales. Sirve únicamente para probar cálculos ingresando datos manualmente.</Text><Card><Label>CALCULAR RUTA POR CARRETERA · PRUEBA</Label><Text style={{color:C.muted,fontSize:12,marginBottom:8}}>Usa tu GPS y las direcciones para estimar recogida, viaje y kilómetros totales. Las direcciones se consultan en servicios de mapas de OpenStreetMap.</Text><Field label="DIRECCIÓN DE RECOGIDA" value={routePickup} onChange={v=>{setRoutePickup(v);setRouteEstimate(null);}}/><Field label="DESTINO DEL PASAJERO" value={routeDestination} onChange={v=>{setRouteDestination(v);setRouteEstimate(null);}}/><Btn title={routeLoading?"CALCULANDO RUTA…":"CALCULAR KILÓMETROS REALES POR CARRETERA"} onPress={()=>void calculateOfferRoute()}/>{routeEstimate&&<View style={{padding:10,backgroundColor:C.panel2,borderRadius:10,marginTop:8}}><Text style={{color:C.green,fontWeight:"900"}}>RUTA ESTIMADA · OPENSTREETMAP</Text><Text style={{color:C.text,fontSize:12,marginTop:5}}>Hasta recogida: {routeEstimate.pickup.distanceKm.toFixed(1)} km · {Math.round(routeEstimate.pickup.durationMinutes)} min</Text><Text style={{color:C.text,fontSize:12,marginTop:4}}>Con pasajero: {routeEstimate.passengerTrip.distanceKm.toFixed(1)} km · {Math.round(routeEstimate.passengerTrip.durationMinutes)} min</Text><Text style={{color:C.green,fontWeight:"900",marginTop:6}}>TOTAL: {routeEstimate.totalDistanceKm.toFixed(1)} km · {Math.round(routeEstimate.totalDurationMinutes)} min</Text><Text style={{color:C.muted,fontSize:10,marginTop:5}}>Estimación del servicio de rutas; puede diferir de la ruta elegida por el conductor o inDrive.</Text></View>}</Card><Card><Field label="APLICACIÓN CONECTADA" value="inDrive" onChange={()=>{}}/><Field label="ORIGEN" value={origin} onChange={setOrigin}/><Field label="DESTINO" value={destination} onChange={setDestination}/><Field label="VALOR OFRECIDO" value={fare} onChange={setFare} keyboardType="numeric" suffix="COP"/><Field label="DISTANCIA TOTAL" value={km} onChange={setKm} keyboardType="decimal-pad" suffix="km"/><Field label="DURACIÓN ESTIMADA" value={minutes} onChange={setMinutes} keyboardType="numeric" suffix="min"/><Field label="DISTANCIA A LA RECOGIDA" value={pickupKm} onChange={setPickupKm} keyboardType="decimal-pad" suffix="km"/></Card><Card><Label>RESULTADO DEL ANÁLISIS</Label><Text style={{fontSize:25,fontWeight:'900',color:result.decision==='ACEPTAR'?C.green:result.decision==='RECHAZAR'?C.red:C.amber}}>{result.decision}</Text><Text style={{color:C.muted,marginTop:6}}>{result.reason}</Text><View style={{height:1,backgroundColor:C.line,marginVertical:14}}/>{[['Ingreso bruto por km',cop(result.grossPerKm)],['Costo estimado por km',cop(result.costPerKm)],['Ganancia neta estimada',cop(result.estimatedNet)],['Ganancia neta por km',cop(result.netPerKm)],['Ganancia neta por hora',cop(result.netPerHour)]].map(([label,value])=><View key={label} style={{flexDirection:'row',justifyContent:'space-between',marginVertical:6}}><Text style={{color:C.muted,fontSize:12}}>{label}</Text><Text style={{color:C.text,fontWeight:'800'}}>{value}</Text></View>)}<Btn title="GUARDAR ANÁLISIS" onPress={analyze}/></Card></>}
   {tab==='ANDROID'&&<><Text style={{color:C.text,fontSize:21,fontWeight:'900',marginBottom:6}}>Conexión con Android</Text><Text style={{color:C.muted,fontSize:12,marginBottom:12}}>Autoriza cada función desde Android. Puedes revocar los permisos cuando quieras.</Text>
    <Card><Label>TUS 3 ACCESOS PRINCIPALES</Label><Text style={{color:C.muted,fontSize:12,marginBottom:12}}>Estos son los tres permisos especiales que necesitas configurar. Los puedes autorizar aquí, sin buscarlos entre otros ajustes.</Text><Text style={{color:C.amber,fontSize:12,marginBottom:12}}>IMPORTANTE: si Android muestra “Configuración restringida” o el interruptor aparece bloqueado, abre Información de la aplicación de RUTA CLARA AI: Ajustes del teléfono → Aplicaciones → RUTA CLARA AI → menú ⋮ → Permitir ajustes restringidos. Confirma y vuelve aquí para activar Lectura de pantalla y Acceso a notificaciones. Android exige esta confirmación manual en algunas instalaciones por APK.</Text>
     {[{key:'accessibility',title:'1. LECTURA DE PANTALLA',kind:'accessibility',ok:androidPermissions.accessibility},{key:'overlay',title:'2. VENTANA FLOTANTE',kind:'overlay',ok:androidPermissions.overlay},{key:'notificationListener',title:'3. ACCESO A NOTIFICACIONES',kind:'listener',ok:androidPermissions.notificationListener}].map(item=><View key={item.key} style={{paddingVertical:9,borderTopWidth:1,borderTopColor:C.line}}><View style={{flexDirection:'row',justifyContent:'space-between',alignItems:'center',marginBottom:7}}><Text style={{color:C.text,fontWeight:'900',fontSize:12,flex:1}}>{item.title}</Text><Text style={{color:item.ok?C.green:C.amber,fontSize:11,fontWeight:'900'}}>{item.ok?'AUTORIZADO':'PENDIENTE'}</Text></View><Btn title={item.ok?'REVISAR PERMISO':'AUTORIZAR'} onPress={()=>openAndroidSetting(item.kind as 'accessibility'|'overlay'|'listener')}/></View>)}
     <Btn title={androidLoading?'COMPROBANDO…':'CONFIGURAR LOS 3 PASO A PASO'} onPress={requestAllNecessaryPermissions}/>
    </Card>
    <Card><Label>CONFIGURACIÓN INICIAL DE PERMISOS</Label><Text style={{color:C.muted,fontSize:12,marginBottom:10}}>Los permisos de notificaciones normales y ubicación son complementarios. Los tres accesos especiales se configuran en la tarjeta principal, uno por uno.</Text><Btn title={androidLoading?'COMPROBANDO…':'SOLICITAR TODOS LOS PERMISOS NECESARIOS'} onPress={requestAllNecessaryPermissions}/><Text style={{color:C.muted,fontSize:11,marginTop:8}}>La ubicación se usa solo cuando la solicitas y mientras la aplicación está abierta; no activamos rastreo permanente ni ubicación en segundo plano.</Text></Card>
    <Card><Label>NOTIFICACIONES DE RUTA CLARA</Label><Text style={{color:C.muted,fontSize:12,marginBottom:10}}>Permite que esta aplicación te envíe alertas. Android 13 o superior solicita autorización.</Text><Btn title={androidPermissions.notifications?'NOTIFICACIONES AUTORIZADAS':'ACTIVAR NOTIFICACIONES'} onPress={requestNotifications}/></Card>
    <Card><Label>UBICACIÓN DEL CONDUCTOR</Label><Text style={{color:C.muted,fontSize:12,marginBottom:10}}>Permite usar tu posición actual como origen del viaje. Solo se consulta cuando pulsas el botón y mientras RUTA CLARA AI está abierta; no rastreamos tu ubicación en segundo plano.</Text><Btn title={androidPermissions.location?"UBICACIÓN AUTORIZADA · ACTUALIZAR ORIGEN":"PERMITIR UBICACIÓN Y USAR COMO ORIGEN"} onPress={requestLocation}/><Text style={{color:androidPermissions.location?C.green:C.amber,fontSize:12,marginTop:8}}>{androidPermissions.location?"Permiso concedido":"Pendiente de autorización"}</Text></Card>
    <Card><Label>LECTURA DE AVISOS DE VIAJES</Label><Text style={{color:C.muted,fontSize:12,marginBottom:10}}>Autoriza el acceso especial para detectar notificaciones compatibles de Uber Driver, DiDi e inDrive.</Text><Btn title={androidPermissions.notificationListener?'ACCESO AUTORIZADO · REVISAR':'AUTORIZAR ACCESO A NOTIFICACIONES'} onPress={()=>openAndroidSetting('listener')}/><Text style={{color:androidPermissions.notificationListener?C.green:C.amber,fontSize:12,marginTop:8}}>{androidPermissions.notificationListener?'Permiso concedido':'Pendiente de autorización en Android'}</Text></Card>
    <Card><Label>VENTANA FLOTANTE</Label><Text style={{color:C.muted,fontSize:12,marginBottom:10}}>Permite mostrar una tarjeta de análisis encima de otras aplicaciones. La ventana flotante se habilita por separado.</Text><Btn title={androidPermissions.overlay?'VENTANA FLOTANTE AUTORIZADA · REVISAR':'AUTORIZAR VENTANA FLOTANTE'} onPress={()=>openAndroidSetting('overlay')}/><Text style={{color:androidPermissions.overlay?C.green:C.amber,fontSize:12,marginTop:8}}>{androidPermissions.overlay?'Permiso concedido':'Pendiente de autorización en Android'}</Text></Card>
    <Card><Label>ASISTENCIA PARA LEER OFERTAS EN PANTALLA</Label><Text style={{color:C.muted,fontSize:12,marginBottom:10}}>Permite leer el contenido visible de ofertas únicamente en Uber Driver, DiDi e inDrive. Android exige que actives este permiso manualmente. RUTA CLARA AI solo leerá esas pantallas cuando el copiloto esté ACTIVADO; PAUSAR detiene la lectura y DESACTIVAR apaga el copiloto.</Text><Btn title={androidPermissions.accessibility?'LECTURA DE PANTALLA AUTORIZADA · REVISAR':'AUTORIZAR LECTURA DE PANTALLA'} onPress={()=>openAndroidSetting('accessibility')}/><Text style={{color:androidPermissions.accessibility?C.green:C.amber,fontSize:12,marginTop:8}}>{androidPermissions.accessibility?'Permiso concedido':'Pendiente de autorización en Android'}</Text></Card>
    <Card><Label>CONTROL DEL COPILOTO FLOTANTE</Label><Text style={{color:copilotActive?(copilotPaused?C.amber:C.green):C.muted,fontWeight:'900',marginBottom:8}}>{!copilotActive?'DESACTIVADO':copilotPaused?'EN PAUSA':'ACTIVO · LECTURA HABILITADA'}</Text><Text style={{color:C.muted,fontSize:12,marginBottom:10}}>Actívalo antes de salir de RUTA CLARA AI. El servicio seguirá funcionando sobre las aplicaciones de conducción. El flotante conserva los controles aunque cambies de aplicación.</Text>{!copilotActive?<Btn title="ACTIVAR COPILOTO AI" onPress={activateCopilot}/>:<><View style={{flexDirection:'row',gap:8}}>{copilotPaused?<View style={{flex:1}}><Btn title="REANUDAR" onPress={resumeCopilot}/></View>:<View style={{flex:1}}><Btn title="PAUSAR" onPress={pauseCopilot}/></View>}<View style={{flex:1}}><Btn title="DESACTIVAR" onPress={deactivateCopilot}/></View></View></>}</Card>
    <Card><View style={{flexDirection:'row',justifyContent:'space-between',alignItems:'center'}}><Label>AVISOS DETECTADOS</Label><TouchableOpacity onPress={refreshNotices}><Text style={{color:C.green,fontWeight:'900'}}>{androidLoading?'ACTUALIZANDO…':'ACTUALIZAR'}</Text></TouchableOpacity></View>
    {capturedNotices.length?capturedNotices.map((n,i)=><View key={String(n.receivedAt)+i} style={{paddingVertical:9,borderBottomWidth:i===capturedNotices.length-1?0:1,borderBottomColor:C.line}}><Text style={{color:C.green,fontSize:11,fontWeight:'900'}}>{n.packageName}</Text><Text style={{color:C.text,fontWeight:'800',marginTop:3}}>{n.title||'Aviso de viaje'}</Text><Text style={{color:C.muted,fontSize:12,marginTop:3}}>{n.text}</Text><Text style={{color:C.muted,fontSize:10,marginTop:4}}>{new Date(n.receivedAt).toLocaleString('es-CO')}</Text></View>):<Text style={{color:C.muted,fontSize:12}}>Todavía no hay avisos compatibles. Autoriza el acceso y pulsa actualizar después de recibir una oferta.</Text>}
    <Text style={{color:C.muted,fontSize:11,marginTop:10}}>La información se muestra tal como aparece en la notificación. Los datos extraídos son una lectura preliminar y deben confirmarse antes de decidir.</Text>
    {capturedNotices.map((n,i)=>{const p=parseCapturedNotice(n);const complete=p.fare!==null&&p.km!==null&&p.minutes!==null&&p.km>0&&p.minutes>0;const evaluation=complete?evaluateOffer({fare:p.fare as number,km:p.km as number,minutes:p.minutes as number,pickupKm:p.pickupKm},settings):null;return <Card key={'analysis-'+n.receivedAt+'-'+i}><Label>{'ANÁLISIS PRELIMINAR · '+p.platform.toUpperCase()}</Label><Text style={{color:C.text,fontWeight:'800',marginTop:5}}>{complete?'Oferta reconocida':'Faltan datos para calcular'}</Text>{complete?<><Text style={{color:C.muted,fontSize:12,marginTop:5}}>Pago: {cop(p.fare as number)} · Distancia: {p.km} km · Tiempo: {p.minutes} min</Text><Text style={{color:evaluation?.decision==='ACEPTAR'?C.green:evaluation?.decision==='RECHAZAR'?C.red:C.amber,fontWeight:'900',fontSize:20,marginTop:8}}>RECOMENDACIÓN: {evaluation?.decision}</Text><Text style={{color:C.muted,fontSize:12,marginTop:4}}>{evaluation?.reason} Neto estimado: {cop(evaluation?.estimatedNet||0)}.</Text><Btn title="REVISAR ESTA OFERTA" onPress={()=>{setPlatform(p.platform);setFare(String(p.fare));setKm(String(p.km));setMinutes(String(p.minutes));setPickupKm(p.pickupKm===null?'':String(p.pickupKm));setTab('ANALIZAR');}}/></>:<Text style={{color:C.amber,fontSize:12,marginTop:5}}>No se detectaron de forma fiable tarifa, kilómetros y minutos en el aviso. No se emitirá una recomendación incompleta.</Text>}</Card>;})}</Card>
    <Btn title="COMPROBAR PERMISOS" onPress={refreshAndroid}/>
   </>}
   {tab==='HISTORIAL'&&<><Text style={{color:C.text,fontSize:21,fontWeight:'900',marginBottom:12}}>Historial de ofertas</Text>{offers.length?offers.map(o=><Card key={o.id}><Text style={{color:C.text,fontWeight:'800'}}>{o.platform} · {o.origin} → {o.destination}</Text><Text style={{color:C.muted,marginTop:6}}>{new Date(o.createdAt).toLocaleString('es-CO')} · {o.km} km · {cop(o.fare)}</Text><Text style={{color:o.decision==='ACEPTAR'?C.green:o.decision==='RECHAZAR'?C.red:C.amber,fontWeight:'900',marginTop:6}}>{o.decision} · Neto: {cop(o.estimatedNet)}</Text><Text style={{color:C.muted,fontSize:12,marginTop:5}}>{o.reason}</Text></Card>):<Card><Text style={{color:C.muted}}>Tu historial aparecerá aquí después del primer análisis.</Text></Card>}</>}
   {tab==='AJUSTES'&&<><Text style={{color:C.text,fontSize:21,fontWeight:'900',marginBottom:12}}>Tu rentabilidad</Text><Card><Label>PERSONALIZAR TU ASISTENTE</Label><Field label="¿CÓMO QUIERES QUE TE LLAME?" value={driverName} onChange={v=>{setDriverName(v);if(RutaClaraAndroid)void RutaClaraAndroid.setDriverName(v);}}/><Text style={{color:C.muted,fontSize:12}}>El muñequito usará este nombre al saludarte por voz.</Text></Card><Card><Field label="MÍNIMO DE INGRESO BRUTO POR KM" value={String(settings.minimumPerKm)} onChange={v=>update('minimumPerKm',v)} keyboardType="numeric" suffix="COP/km"/><Field label="PRECIO DEL COMBUSTIBLE" value={String(settings.fuelPrice)} onChange={v=>update('fuelPrice',v)} keyboardType="numeric" suffix="COP/L"/><Field label="RENDIMIENTO DEL VEHÍCULO" value={String(settings.kmPerLiter)} onChange={v=>update('kmPerLiter',v)} keyboardType="decimal-pad" suffix="km/L"/><Field label="MANTENIMIENTO POR KM" value={String(settings.maintenancePerKm)} onChange={v=>update('maintenancePerKm',v)} keyboardType="numeric" suffix="COP/km"/><Field label="OTROS COSTOS POR KM" value={String(settings.otherCostPerKm)} onChange={v=>update('otherCostPerKm',v)} keyboardType="numeric" suffix="COP/km"/><Field label="OBJETIVO DE GANANCIA NETA POR HORA" value={String(settings.targetNetPerHour)} onChange={v=>update('targetNetPerHour',v)} keyboardType="numeric" suffix="COP/h"/><Field label="DISTANCIA MÁXIMA A LA RECOGIDA" value={String(settings.maxPickupKm)} onChange={v=>update('maxPickupKm',v)} keyboardType="decimal-pad" suffix="km"/></Card><Text style={{color:C.muted,fontSize:12}}>Los cálculos son estimaciones. Ajusta los costos a tu vehículo y gastos reales.</Text></>}
  </ScrollView>
  <View style={{flexDirection:'row',borderTopWidth:1,borderTopColor:C.line,backgroundColor:'#0D1725',paddingBottom:8,paddingTop:9}}>{tabs.map(t=><TouchableOpacity key={t} onPress={()=>setTab(t)} style={{flex:1,alignItems:'center',paddingVertical:8}}><Text style={{color:tab===t?C.green:C.muted,fontWeight:'900',fontSize:10}}>{t}</Text></TouchableOpacity>)}</View>
 </View>;
}
