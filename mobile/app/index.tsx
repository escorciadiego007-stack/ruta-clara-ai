import React, { useEffect, useMemo, useState } from 'react';
import * as Speech from 'expo-speech';
import { Alert, AppState, PermissionsAndroid, Platform, ScrollView, Switch, Text, TouchableOpacity, View } from 'react-native';
import { requireNativeModule } from 'expo-modules-core';
import { Card, Label, Btn, Field, C } from '../src/components/UI';
import { DriverSettings, Offer, DEFAULT_SETTINGS } from '../src/lib/types';
import { evaluateOffer, cop } from '../src/lib/profitability';
import { loadSettings, saveSettings, loadOffers, saveOffers } from '../src/lib/storage';

type Tab = 'INICIO' | 'ANALIZAR' | 'HISTORIAL' | 'AJUSTES' | 'ANDROID';
type Mode = 'ASISTIDO' | 'AUTOMÁTICO';
type AndroidPermissions = { notifications:boolean; notificationListener:boolean; overlay:boolean; accessibility:boolean; location:boolean };
type CapturedNotice = { packageName:string; title:string; text:string; receivedAt:number };
type ParsedNotice = { fare:number|null; km:number|null; minutes:number|null; platform:string; raw:string };
function parseOfferText(rawText:string, packageName:string):ParsedNotice {
 const raw=rawText.replace(/\\u00a0/g,' ');
 const platform=packageName.includes('uber')?'Uber':packageName.includes('didi')?'DiDi':packageName.toLowerCase().includes('indriver')?'inDrive':'Plataforma';
 const money=raw.match(/(?:\\$\\s*|COP\\s*)(\\d{1,3}(?:[. ,]\\d{3})+|\\d{4,})|((?:\\d{1,3}(?:[. ,]\\d{3})+|\\d{4,}))\\s*(?:COP|pesos)/i);
 const distance=raw.match(/(\\d+(?:[.,]\\d+)?)\\s*(?:km|kil[oó]metros?)\\b/i);
 const duration=raw.match(/(\\d{1,3})\\s*(?:min|minutos?)\\b/i);
 const fare=money?Number((money[1]||money[2]).replace(/[. ,]/g,'')):null;
 const km=distance?Number(distance[1].replace(',','.')):null;
 const minutes=duration?Number(duration[1]):null;
 return {fare:Number.isFinite(fare as number)?fare:null,km:Number.isFinite(km as number)?km:null,minutes:Number.isFinite(minutes as number)?minutes:null,platform,raw};
}
function parseCapturedNotice(n:CapturedNotice):ParsedNotice {
 return parseOfferText(n.title+' '+n.text,n.packageName);
}
const RutaClaraAndroid = Platform.OS === 'android' ? requireNativeModule<any>('RutaClaraAndroid') : null;
export default function Home() {
 const [tab,setTab]=useState<Tab>('INICIO'),[mode,setMode]=useState<Mode>('ASISTIDO');
 const [voiceActive,setVoiceActive]=useState(false);
 const [androidPermissions,setAndroidPermissions]=useState<AndroidPermissions>({notifications:false,notificationListener:false,overlay:false,accessibility:false,location:false});
 const [capturedNotices,setCapturedNotices]=useState<CapturedNotice[]>([]);
 const [androidLoading,setAndroidLoading]=useState(false);
 const [copilotActive,setCopilotActive]=useState(false),[copilotPaused,setCopilotPaused]=useState(false),[automaticExecution,setAutomaticExecution]=useState(false);
 const [screenPreview,setScreenPreview]=useState(''),[screenPackage,setScreenPackage]=useState('');
 const [settings,setSettings]=useState<DriverSettings>(DEFAULT_SETTINGS),[offers,setOffers]=useState<Offer[]>([]);
 const [fare,setFare]=useState('18000'),[km,setKm]=useState('6.5'),[minutes,setMinutes]=useState('22'),[platform,setPlatform]=useState('Uber');
 const [origin,setOrigin]=useState('Punto de recogida'),[destination,setDestination]=useState('Destino del viaje');
 useEffect(()=>{(async()=>{setSettings(await loadSettings());setOffers(await loadOffers());})();},[]);
 // El copiloto solo se inicia cuando el conductor pulsa ACTIVAR.


 async function refreshAndroid(){
  if(Platform.OS!=='android'||!RutaClaraAndroid)return;
  try{
   const [p,n,s]=await Promise.all([RutaClaraAndroid.getPermissionStatus(),RutaClaraAndroid.getCapturedNotifications(),RutaClaraAndroid.getCopilotStatus()]);
   setAndroidPermissions(p);setCapturedNotices(n);
   setCopilotActive(!!s.active);setCopilotPaused(!!s.paused);setScreenPreview(s.lastScreenText||'');setScreenPackage(s.lastScreenPackage||'');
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
 async function requestNotifications(){
  if(Platform.OS!=='android')return;
  if(Number(Platform.Version)>=33){
   const result=await PermissionsAndroid.request(PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS);
   Alert.alert('Notificaciones',result===PermissionsAndroid.RESULTS.GRANTED?'Permiso concedido.':'El permiso no fue concedido.');
  }
  await refreshAndroid();
 }
 async function requestAllNecessaryPermissions(){
  if(Platform.OS!=='android'||!RutaClaraAndroid)return;
  setAndroidLoading(true);
  try{
   let p=await RutaClaraAndroid.getPermissionStatus();
   if(!p.notifications&&Number(Platform.Version)>=33){
    const result=await PermissionsAndroid.request(PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS);
    if(result!==PermissionsAndroid.RESULTS.GRANTED){
     Alert.alert('Permiso pendiente','Android no concedió las notificaciones. Puedes volver a intentarlo desde esta pantalla.');
     await refreshAndroid();return;
    }
    p=await RutaClaraAndroid.getPermissionStatus();
   }
   if(!p.location){
    const locationResult=await PermissionsAndroid.requestMultiple([PermissionsAndroid.PERMISSIONS.ACCESS_COARSE_LOCATION,PermissionsAndroid.PERMISSIONS.ACCESS_FINE_LOCATION]);
    const locationGranted=locationResult[PermissionsAndroid.PERMISSIONS.ACCESS_COARSE_LOCATION]===PermissionsAndroid.RESULTS.GRANTED||locationResult[PermissionsAndroid.PERMISSIONS.ACCESS_FINE_LOCATION]===PermissionsAndroid.RESULTS.GRANTED;
    if(!locationGranted){Alert.alert('Ubicación pendiente','Puedes conceder el permiso desde la tarjeta UBICACIÓN DEL CONDUCTOR.');await refreshAndroid();return;}
    p=await RutaClaraAndroid.getPermissionStatus();
   }
   await refreshAndroid();
   if(!p.notificationListener){
    Alert.alert('Permiso 2: avisos de viajes','Activa RUTA CLARA AI en el acceso a notificaciones. Android mostrará una pantalla del sistema; debes autorizarlo manualmente.',[{text:'Continuar',onPress:()=>void openAndroidSetting('listener')}]);
    return;
   }
   if(!p.overlay){
    Alert.alert('Permiso 3: ventana flotante','Permite que RUTA CLARA AI se muestre encima de otras aplicaciones. Debes habilitarlo en los ajustes de Android.',[{text:'Continuar',onPress:()=>void openAndroidSetting('overlay')}]);
    return;
   }
   if(!p.accessibility){
    Alert.alert('Permiso necesario para leer ofertas','Activa la asistencia de RUTA CLARA AI. Así podrá leer el contenido visible de las ofertas solo en Uber Driver, DiDi e inDrive, cuando el copiloto esté activado.',[{text:'Abrir accesibilidad',onPress:()=>void openAndroidSetting('accessibility')},{text:'Ahora no',style:'cancel'}]);
    return;
   }
   Alert.alert('Configuración lista','Ya puedes activar el copiloto. La lectura de pantalla comenzará únicamente cuando pulses ACTIVAR.');
  }catch(e){Alert.alert('Permisos de Android','No fue posible completar la configuración. Puedes autorizar cada función desde esta pantalla.');}
  finally{setAndroidLoading(false);}
 }
 async function openAndroidSetting(kind:'listener'|'overlay'|'accessibility'){
  if(!RutaClaraAndroid)return;
  try{
   if(kind==='listener')await RutaClaraAndroid.openNotificationListenerSettings();
   if(kind==='overlay')await RutaClaraAndroid.openOverlaySettings();
   if(kind==='accessibility')await RutaClaraAndroid.openAccessibilitySettings();
  }catch(e){Alert.alert('No se pudo abrir Ajustes','Abre los permisos desde los ajustes de Android.');}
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
   targetNetPerHour:settings.targetNetPerHour
  });
 }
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
  const sub=AppState.addEventListener('change',state=>{if(state==='active'&&tab==='ANDROID')void refreshAndroid();});
  return ()=>sub.remove();
 },[tab]);
 const result=useMemo(()=>evaluateOffer({fare:Number(fare)||0,km:Number(km)||0.01,minutes:Number(minutes)||1},settings),[fare,km,minutes,settings]);
 const screenOffer=useMemo(()=>parseOfferText(screenPreview,screenPackage),[screenPreview,screenPackage]);
 const screenOfferComplete=screenOffer.fare!==null&&screenOffer.km!==null&&screenOffer.minutes!==null&&screenOffer.km>0&&screenOffer.minutes>0;
 const screenEvaluation=useMemo(()=>screenOfferComplete?evaluateOffer({fare:screenOffer.fare as number,km:screenOffer.km as number,minutes:screenOffer.minutes as number},settings):null,[screenOfferComplete,screenOffer.fare,screenOffer.km,screenOffer.minutes,settings]);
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
  const r=evaluateOffer({fare:f,km:k,minutes:m},settings);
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
  <View style={{paddingHorizontal:20,paddingTop:20,paddingBottom:12}}><Text style={{color:C.green,fontSize:11,fontWeight:'900',letterSpacing:2}}>COPILOTO DEL CONDUCTOR</Text><Text style={{color:C.text,fontSize:25,fontWeight:'900'}}>RUTA CLARA AI</Text></View>
  <ScrollView contentContainerStyle={{paddingHorizontal:18,paddingBottom:24}}>
   {tab==='INICIO'&&<><Text style={{color:C.muted,marginBottom:14}}>Tu jornada, bajo control.</Text>
    <Card><Label>ASISTENTE DE VOZ</Label><Btn title={voiceActive?'DESACTIVAR ASISTENTE':'ACTIVAR ASISTENTE DE VOZ'} onPress={toggleVoice}/><Text style={{color:C.muted,fontSize:12,marginTop:8}}>{voiceActive?'Asistente activado. Puedes detenerlo cuando quieras.':'Al activarlo, RUTA CLARA AI confirma que está listo para analizar tus viajes.'}</Text></Card>
    <Card><Label>GANANCIA NETA ESTIMADA HOY</Label><Text style={{color:C.green,fontSize:32,fontWeight:'900'}}>{cop(net)}</Text><Text style={{color:C.muted,fontSize:12}}>Basada en los análisis guardados; no son datos de las plataformas.</Text></Card>
    <View style={{flexDirection:'row',gap:10}}><Card style={{flex:1}}><Label>OFERTAS</Label><Text style={{color:C.text,fontSize:25,fontWeight:'900'}}>{today.length}</Text></Card><Card style={{flex:1}}><Label>ACEPTABLES</Label><Text style={{color:C.green,fontSize:25,fontWeight:'900'}}>{today.filter(o=>o.decision==='ACEPTAR').length}</Text></Card></View>
    <Card><Label>MODO DE FUNCIONAMIENTO</Label><View style={{flexDirection:'row',gap:8}}>{(['ASISTIDO','AUTOMÁTICO'] as Mode[]).map(m=><TouchableOpacity key={m} onPress={()=>setMode(m)} style={{flex:1,padding:12,borderRadius:12,backgroundColor:mode===m?'#16442f':C.panel2,borderWidth:1,borderColor:mode===m?C.green:C.line}}><Text style={{color:mode===m?C.green:C.text,textAlign:'center',fontWeight:'900',fontSize:12}}>{m}</Text></TouchableOpacity>)}</View><Text style={{color:C.muted,marginTop:10,fontSize:12}}>{mode==='ASISTIDO'?'Te recomienda; tú decides si aceptas o rechazas.':'Puede ejecutar acciones configuradas sobre ofertas detectadas. Pruébalo primero con el vehículo detenido y verifica cada resultado.'}</Text><View style={{flexDirection:'row',alignItems:'center',justifyContent:'space-between',marginTop:12}}><View style={{flex:1,paddingRight:10}}><Text style={{color:C.text,fontWeight:'900',fontSize:12}}>PERMITIR ACCIONES AUTOMÁTICAS</Text><Text style={{color:C.muted,fontSize:11,marginTop:4}}>Activa esta opción para permitir que el copiloto ejecute las acciones configuradas cuando esté en modo automático.</Text></View><Switch value={automaticExecution} onValueChange={async value=>{setAutomaticExecution(value);try{await saveAutomationConfig(value);}catch(e){Alert.alert('Configuración automática','No se pudieron guardar las reglas en Android.');}}} trackColor={{false:C.line,true:C.green}} thumbColor={automaticExecution?C.text:'#B8C2CC'}/></View></Card>
    <Btn title="ANÁLISIS MANUAL DE PRUEBA" onPress={()=>setTab('ANALIZAR')}/><Btn title="CONFIGURAR Y ACTIVAR COPILOTO" onPress={()=>setTab('ANDROID')}/>
   </>}
   {tab==='ANALIZAR'&&<><Text style={{color:C.text,fontSize:21,fontWeight:'900',marginBottom:6}}>Análisis manual de prueba</Text><Text style={{color:C.amber,fontSize:12,marginBottom:12}}>Esta pantalla no busca viajes ni lee ofertas reales. Sirve únicamente para probar cálculos ingresando datos manualmente.</Text><Card><Field label="APLICACIÓN DE VIAJES" value={platform} onChange={setPlatform}/><Field label="ORIGEN" value={origin} onChange={setOrigin}/><Field label="DESTINO" value={destination} onChange={setDestination}/><Field label="VALOR OFRECIDO" value={fare} onChange={setFare} keyboardType="numeric" suffix="COP"/><Field label="DISTANCIA TOTAL" value={km} onChange={setKm} keyboardType="decimal-pad" suffix="km"/><Field label="DURACIÓN ESTIMADA" value={minutes} onChange={setMinutes} keyboardType="numeric" suffix="min"/></Card><Card><Label>RESULTADO DEL ANÁLISIS</Label><Text style={{fontSize:25,fontWeight:'900',color:result.decision==='ACEPTAR'?C.green:result.decision==='RECHAZAR'?C.red:C.amber}}>{result.decision}</Text><Text style={{color:C.muted,marginTop:6}}>{result.reason}</Text><View style={{height:1,backgroundColor:C.line,marginVertical:14}}/>{[['Ingreso bruto por km',cop(result.grossPerKm)],['Costo estimado por km',cop(result.costPerKm)],['Ganancia neta estimada',cop(result.estimatedNet)],['Ganancia neta por km',cop(result.netPerKm)],['Ganancia neta por hora',cop(result.netPerHour)]].map(([label,value])=><View key={label} style={{flexDirection:'row',justifyContent:'space-between',marginVertical:6}}><Text style={{color:C.muted,fontSize:12}}>{label}</Text><Text style={{color:C.text,fontWeight:'800'}}>{value}</Text></View>)}<Btn title="GUARDAR ANÁLISIS" onPress={analyze}/></Card></>}
   {tab==='ANDROID'&&<><Text style={{color:C.text,fontSize:21,fontWeight:'900',marginBottom:6}}>Conexión con Android</Text><Text style={{color:C.muted,fontSize:12,marginBottom:12}}>Autoriza cada función desde Android. Puedes revocar los permisos cuando quieras.</Text>
    <Card><Label>CONFIGURACIÓN INICIAL DE PERMISOS</Label><Text style={{color:C.muted,fontSize:12,marginBottom:10}}>Solicita y configura, paso a paso, notificaciones, ubicación, lectura de avisos, ventana flotante y asistencia opcional. Android exige que autorices manualmente los accesos especiales.</Text><Btn title={androidLoading?'COMPROBANDO…':'SOLICITAR TODOS LOS PERMISOS NECESARIOS'} onPress={requestAllNecessaryPermissions}/><Text style={{color:C.muted,fontSize:11,marginTop:8}}>La ubicación se usa solo cuando la solicitas y mientras la aplicación está abierta; no activamos rastreo permanente ni ubicación en segundo plano.</Text></Card>
    <Card><Label>NOTIFICACIONES DE RUTA CLARA</Label><Text style={{color:C.muted,fontSize:12,marginBottom:10}}>Permite que esta aplicación te envíe alertas. Android 13 o superior solicita autorización.</Text><Btn title={androidPermissions.notifications?'NOTIFICACIONES AUTORIZADAS':'ACTIVAR NOTIFICACIONES'} onPress={requestNotifications}/></Card>
    <Card><Label>UBICACIÓN DEL CONDUCTOR</Label><Text style={{color:C.muted,fontSize:12,marginBottom:10}}>Permite usar tu posición actual como origen del viaje. Solo se consulta cuando pulsas el botón y mientras RUTA CLARA AI está abierta; no rastreamos tu ubicación en segundo plano.</Text><Btn title={androidPermissions.location?"UBICACIÓN AUTORIZADA · ACTUALIZAR ORIGEN":"PERMITIR UBICACIÓN Y USAR COMO ORIGEN"} onPress={requestLocation}/><Text style={{color:androidPermissions.location?C.green:C.amber,fontSize:12,marginTop:8}}>{androidPermissions.location?"Permiso concedido":"Pendiente de autorización"}</Text></Card>
    <Card><Label>LECTURA DE AVISOS DE VIAJES</Label><Text style={{color:C.muted,fontSize:12,marginBottom:10}}>Autoriza el acceso especial para detectar notificaciones compatibles de Uber Driver, DiDi e inDrive.</Text><Btn title={androidPermissions.notificationListener?'ACCESO AUTORIZADO · REVISAR':'AUTORIZAR ACCESO A NOTIFICACIONES'} onPress={()=>openAndroidSetting('listener')}/><Text style={{color:androidPermissions.notificationListener?C.green:C.amber,fontSize:12,marginTop:8}}>{androidPermissions.notificationListener?'Permiso concedido':'Pendiente de autorización en Android'}</Text></Card>
    <Card><Label>VENTANA FLOTANTE</Label><Text style={{color:C.muted,fontSize:12,marginBottom:10}}>Permite mostrar una tarjeta de análisis encima de otras aplicaciones. La ventana flotante se habilita por separado.</Text><Btn title={androidPermissions.overlay?'VENTANA FLOTANTE AUTORIZADA · REVISAR':'AUTORIZAR VENTANA FLOTANTE'} onPress={()=>openAndroidSetting('overlay')}/><Text style={{color:androidPermissions.overlay?C.green:C.amber,fontSize:12,marginTop:8}}>{androidPermissions.overlay?'Permiso concedido':'Pendiente de autorización en Android'}</Text></Card>
    <Card><Label>ASISTENCIA PARA LEER OFERTAS EN PANTALLA</Label><Text style={{color:C.muted,fontSize:12,marginBottom:10}}>Permite leer el contenido visible de ofertas únicamente en Uber Driver, DiDi e inDrive. Android exige que actives este permiso manualmente. RUTA CLARA AI solo leerá esas pantallas cuando el copiloto esté ACTIVADO; PAUSAR detiene la lectura y DESACTIVAR apaga el copiloto.</Text><Btn title={androidPermissions.accessibility?'LECTURA DE PANTALLA AUTORIZADA · REVISAR':'AUTORIZAR LECTURA DE PANTALLA'} onPress={()=>openAndroidSetting('accessibility')}/><Text style={{color:androidPermissions.accessibility?C.green:C.amber,fontSize:12,marginTop:8}}>{androidPermissions.accessibility?'Permiso concedido':'Pendiente de autorización en Android'}</Text></Card>
    <Card><Label>CONTROL DEL COPILOTO FLOTANTE</Label><Text style={{color:copilotActive?(copilotPaused?C.amber:C.green):C.muted,fontWeight:'900',marginBottom:8}}>{!copilotActive?'DESACTIVADO':copilotPaused?'EN PAUSA':'ACTIVO · LECTURA HABILITADA'}</Text><Text style={{color:C.muted,fontSize:12,marginBottom:10}}>Actívalo antes de salir de RUTA CLARA AI. El servicio seguirá funcionando sobre las aplicaciones de conducción. El flotante conserva los controles aunque cambies de aplicación.</Text>{!copilotActive?<Btn title="ACTIVAR COPILOTO AI" onPress={activateCopilot}/>:<><View style={{flexDirection:'row',gap:8}}>{copilotPaused?<View style={{flex:1}}><Btn title="REANUDAR" onPress={resumeCopilot}/></View>:<View style={{flex:1}}><Btn title="PAUSAR" onPress={pauseCopilot}/></View>}<View style={{flex:1}}><Btn title="DESACTIVAR" onPress={deactivateCopilot}/></View></View></>}</Card>
    <Card><View style={{flexDirection:'row',justifyContent:'space-between',alignItems:'center'}}><Label>LECTURA RECIENTE DE PANTALLA</Label><TouchableOpacity onPress={refreshNotices}><Text style={{color:C.green,fontWeight:'900'}}>ACTUALIZAR</Text></TouchableOpacity></View><Text style={{color:C.muted,fontSize:12}}>{screenPreview?screenPreview.slice(0,1200):'Todavía no hay texto leído. Activa el copiloto y abre una aplicación de conducción.'}</Text>{screenPreview?screenOfferComplete?<View style={{marginTop:12,paddingTop:12,borderTopWidth:1,borderTopColor:C.line}}><Label>ANÁLISIS PRELIMINAR DE LA PANTALLA</Label><Text style={{color:C.text,fontSize:12,marginTop:5}}>Pago: {cop(screenOffer.fare as number)} · Distancia: {screenOffer.km} km · Tiempo: {screenOffer.minutes} min</Text><Text style={{color:screenEvaluation?.decision==='ACEPTAR'?C.green:screenEvaluation?.decision==='RECHAZAR'?C.red:C.amber,fontWeight:'900',fontSize:18,marginTop:8}}>RECOMENDACIÓN: {screenEvaluation?.decision}</Text><Text style={{color:C.muted,fontSize:12,marginTop:4}}>{screenEvaluation?.reason} Neto estimado: {cop(screenEvaluation?.estimatedNet||0)}.</Text><Btn title="REVISAR ESTA OFERTA" onPress={()=>{setPlatform(screenOffer.platform);setFare(String(screenOffer.fare));setKm(String(screenOffer.km));setMinutes(String(screenOffer.minutes));setTab('ANALIZAR');}}/></View>:<Text style={{color:C.amber,fontSize:11,marginTop:10}}>Lectura recibida, pero no se identificaron con suficiente claridad tarifa, kilómetros y minutos. No se calcula una recomendación incompleta.</Text>:null}</Card>
    <Card><View style={{flexDirection:'row',justifyContent:'space-between',alignItems:'center'}}><Label>AVISOS DETECTADOS</Label><TouchableOpacity onPress={refreshNotices}><Text style={{color:C.green,fontWeight:'900'}}>{androidLoading?'ACTUALIZANDO…':'ACTUALIZAR'}</Text></TouchableOpacity></View>
    {capturedNotices.length?capturedNotices.map((n,i)=><View key={String(n.receivedAt)+i} style={{paddingVertical:9,borderBottomWidth:i===capturedNotices.length-1?0:1,borderBottomColor:C.line}}><Text style={{color:C.green,fontSize:11,fontWeight:'900'}}>{n.packageName}</Text><Text style={{color:C.text,fontWeight:'800',marginTop:3}}>{n.title||'Aviso de viaje'}</Text><Text style={{color:C.muted,fontSize:12,marginTop:3}}>{n.text}</Text><Text style={{color:C.muted,fontSize:10,marginTop:4}}>{new Date(n.receivedAt).toLocaleString('es-CO')}</Text></View>):<Text style={{color:C.muted,fontSize:12}}>Todavía no hay avisos compatibles. Autoriza el acceso y pulsa actualizar después de recibir una oferta.</Text>}
    <Text style={{color:C.muted,fontSize:11,marginTop:10}}>La información se muestra tal como aparece en la notificación. Los datos extraídos son una lectura preliminar y deben confirmarse antes de decidir.</Text>
    {capturedNotices.map((n,i)=>{const p=parseCapturedNotice(n);const complete=p.fare!==null&&p.km!==null&&p.minutes!==null&&p.km>0&&p.minutes>0;const evaluation=complete?evaluateOffer({fare:p.fare as number,km:p.km as number,minutes:p.minutes as number},settings):null;return <Card key={'analysis-'+n.receivedAt+'-'+i}><Label>{'ANÁLISIS PRELIMINAR · '+p.platform.toUpperCase()}</Label><Text style={{color:C.text,fontWeight:'800',marginTop:5}}>{complete?'Oferta reconocida':'Faltan datos para calcular'}</Text>{complete?<><Text style={{color:C.muted,fontSize:12,marginTop:5}}>Pago: {cop(p.fare as number)} · Distancia: {p.km} km · Tiempo: {p.minutes} min</Text><Text style={{color:evaluation?.decision==='ACEPTAR'?C.green:evaluation?.decision==='RECHAZAR'?C.red:C.amber,fontWeight:'900',fontSize:20,marginTop:8}}>RECOMENDACIÓN: {evaluation?.decision}</Text><Text style={{color:C.muted,fontSize:12,marginTop:4}}>{evaluation?.reason} Neto estimado: {cop(evaluation?.estimatedNet||0)}.</Text><Btn title="REVISAR ESTA OFERTA" onPress={()=>{setPlatform(p.platform);setFare(String(p.fare));setKm(String(p.km));setMinutes(String(p.minutes));setTab('ANALIZAR');}}/></>:<Text style={{color:C.amber,fontSize:12,marginTop:5}}>No se detectaron de forma fiable tarifa, kilómetros y minutos en el aviso. No se emitirá una recomendación incompleta.</Text>}</Card>;})}</Card>
    <Btn title="COMPROBAR PERMISOS" onPress={refreshAndroid}/>
   </>}
   {tab==='HISTORIAL'&&<><Text style={{color:C.text,fontSize:21,fontWeight:'900',marginBottom:12}}>Historial de ofertas</Text>{offers.length?offers.map(o=><Card key={o.id}><Text style={{color:C.text,fontWeight:'800'}}>{o.platform} · {o.origin} → {o.destination}</Text><Text style={{color:C.muted,marginTop:6}}>{new Date(o.createdAt).toLocaleString('es-CO')} · {o.km} km · {cop(o.fare)}</Text><Text style={{color:o.decision==='ACEPTAR'?C.green:o.decision==='RECHAZAR'?C.red:C.amber,fontWeight:'900',marginTop:6}}>{o.decision} · Neto: {cop(o.estimatedNet)}</Text><Text style={{color:C.muted,fontSize:12,marginTop:5}}>{o.reason}</Text></Card>):<Card><Text style={{color:C.muted}}>Tu historial aparecerá aquí después del primer análisis.</Text></Card>}</>}
   {tab==='AJUSTES'&&<><Text style={{color:C.text,fontSize:21,fontWeight:'900',marginBottom:12}}>Tu rentabilidad</Text><Card><Field label="MÍNIMO DE INGRESO BRUTO POR KM" value={String(settings.minimumPerKm)} onChange={v=>update('minimumPerKm',v)} keyboardType="numeric" suffix="COP/km"/><Field label="PRECIO DEL COMBUSTIBLE" value={String(settings.fuelPrice)} onChange={v=>update('fuelPrice',v)} keyboardType="numeric" suffix="COP/L"/><Field label="RENDIMIENTO DEL VEHÍCULO" value={String(settings.kmPerLiter)} onChange={v=>update('kmPerLiter',v)} keyboardType="decimal-pad" suffix="km/L"/><Field label="MANTENIMIENTO POR KM" value={String(settings.maintenancePerKm)} onChange={v=>update('maintenancePerKm',v)} keyboardType="numeric" suffix="COP/km"/><Field label="OTROS COSTOS POR KM" value={String(settings.otherCostPerKm)} onChange={v=>update('otherCostPerKm',v)} keyboardType="numeric" suffix="COP/km"/><Field label="OBJETIVO DE GANANCIA NETA POR HORA" value={String(settings.targetNetPerHour)} onChange={v=>update('targetNetPerHour',v)} keyboardType="numeric" suffix="COP/h"/></Card><Text style={{color:C.muted,fontSize:12}}>Los cálculos son estimaciones. Ajusta los costos a tu vehículo y gastos reales.</Text></>}
  </ScrollView>
  <View style={{flexDirection:'row',borderTopWidth:1,borderTopColor:C.line,backgroundColor:'#0D1725',paddingBottom:8,paddingTop:9}}>{tabs.map(t=><TouchableOpacity key={t} onPress={()=>setTab(t)} style={{flex:1,alignItems:'center',paddingVertical:8}}><Text style={{color:tab===t?C.green:C.muted,fontWeight:'900',fontSize:10}}>{t}</Text></TouchableOpacity>)}</View>
 </View>;
}
