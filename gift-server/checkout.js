/* Provider orders are approved here, but the server captures only at Send Gift. */
const [token,deadlineText]=location.hash.slice(1).split(':');
const deadline=Number(deadlineText);
const ui=Object.fromEntries(['steps','recipient','channel','address','addressLabel','contacts',
  'payment','paypal','venmo','send','sendGift','retry','resumeOrder','status'].map(id=>[id,document.getElementById(id)]));
const auth={Authorization:'Bearer '+token};
const addressKey='seven-days-recipient:'+token;
let orderReady=false,approved=false,capturing=false;
const text=value=>{ui.status.textContent=value;};

async function api(path,data){
  const response=await fetch(path,data===undefined?{headers:auth,cache:'no-store'}:{
    method:'POST',headers:{...auth,'Content-Type':'application/json'},
    body:JSON.stringify(data),keepalive:path==='/api/capture',
  });
  const result=await response.json();
  if(!response.ok)throw Error(result.error||'Checkout unavailable.');
  return result;
}
function selected(){
  return {channel:ui.channel.value,address:ui.address.value.trim()};
}
function valid(){
  const {channel,address}=selected();
  return channel==='sms'?/^\+?[0-9]{7,15}$/.test(address.replace(/[\s().-]/g,'')):
    /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(address);
}
function update(){
  const sms=ui.channel.value==='sms';
  ui.address.type=sms?'tel':'email';
  ui.addressLabel.textContent=sms?'Phone number':'Email address';
  ui.contacts.hidden=!sms||typeof navigator.contacts?.select!=='function';
  ui.payment.hidden=!orderReady||approved||!valid();
}
function approvedView(gift){
  approved=true;
  ui.payment.hidden=true;
  ui.recipient.disabled=true;
  ui.steps.textContent='Send the gift.';
  const {channel,address}=selected();
  if(!valid()||channel!==gift.channel){
    ui.recipient.disabled=false;
    ui.steps.textContent='Enter the original recipient to resume.';
    return;
  }
  const message='You’ve been sent a gift. You can redeem your gift by clicking this link: '+gift.link;
  const to=channel==='sms'?encodeURIComponent(address.replace(/[\s().-]/g,'')):
    encodeURIComponent(address).replace(/%40/gi,'@');
  ui.sendGift.href=channel==='sms'?'sms:'+to+'?body='+encodeURIComponent(message):
    'mailto:'+to+'?subject='+encodeURIComponent('You’ve been sent a gift')+'&body='+encodeURIComponent(message);
  ui.send.hidden=false;
  text('Payment approved. Nothing has been charged.');
}

async function createOrder(){
  if(!valid())throw Error('First pick the recipient.');
  const choice=selected();
  try{sessionStorage.setItem(addressKey,JSON.stringify(choice));}catch{}
  ui.recipient.disabled=true;
  const {orderId}=await api('/api/order',{...choice,deadline});
  return {orderId};
}
function setPaid(){
  ui.recipient.disabled=true;
  ui.payment.hidden=true;
  ui.send.hidden=true;
  ui.steps.textContent='Gift activated.';
  text('Sandbox payment cleared. Return to SevenDays.');
}
async function capture(){
  if(capturing)return;
  capturing=true;
  ui.retry.hidden=true;
  text('Confirming payment…');
  try{
    const gift=await api('/api/capture',{});
    if(gift.state!=='paid')throw Error('The payment didn’t clear.');
    setPaid();
  }catch(e){
    text(e.message||'Couldn’t confirm the payment. Try again.');
    ui.retry.hidden=false;
  }finally{capturing=false;}
}
ui.sendGift.addEventListener('click',event=>{
  if(!approved||!ui.sendGift.hasAttribute('href')||capturing){event.preventDefault();return;}
  // Keep the browser user gesture for sms:/mailto:. No delivery receipt is implied.
  capture();
});
ui.retry.addEventListener('click',capture);
ui.channel.addEventListener('change',()=>{ui.address.value='';update();});
ui.address.addEventListener('input',update);
ui.contacts.addEventListener('click',async()=>{
  try{
    const [person]=await navigator.contacts.select(['tel'],{multiple:false});
    if(person?.tel?.[0]){ui.address.value=person.tel[0];update();}
  }catch{ text('Enter a number to continue.'); }
});

async function start(){
  if(!/^[a-f0-9]{64}$/.test(token||'')||!Number.isSafeInteger(deadline)){
    ui.recipient.disabled=true;text('Open checkout with STOP in SevenDays.');return;
  }
  try{
    const previous=JSON.parse(sessionStorage.getItem(addressKey));
    if(previous){ui.channel.value=previous.channel;ui.address.value=previous.address;}
  }catch{}
  update();
  const prior=await api('/api/status').catch(()=>null);
  if(prior?.state==='paid'){setPaid();return;}
  if(prior?.state==='approved'){
    const restore=async()=>{
      // Reuse the order endpoint to check the chosen address against the locked recipient.
      try{
        await api('/api/order',{...selected(),deadline});
        ui.resumeOrder.hidden=true;
        approvedView(prior);
      }catch(e){text(e.message);ui.resumeOrder.hidden=false;}
    };
    ui.steps.textContent='Resume your approved gift.';
    ui.channel.value=prior.channel;
    ui.resumeOrder.hidden=false;
    ui.resumeOrder.addEventListener('click',restore);
    update();
    if(valid())await restore();
    return;
  }
  if(prior?.state==='capture_pending'){
    approved=true;
    ui.recipient.disabled=true;
    ui.steps.textContent='Check the approved payment.';
    ui.sendGift.hidden=true;ui.send.hidden=false;ui.retry.hidden=false;
    text('Return to the pending payment. This won’t start a new purchase.');
    return;
  }
  const {clientId}=await api('/api/config');
  if(!clientId)throw Error('PayPal sandbox is not configured.');
  await new Promise((resolve,reject)=>{
    const script=document.createElement('script');
    script.src='https://www.sandbox.paypal.com/web-sdk/v6/core';
    script.onload=resolve;script.onerror=()=>reject(Error('PayPal did not load.'));
    document.head.append(script);
  });
  const sdk=await window.paypal.createInstance({
    clientId,components:['paypal-payments','venmo-payments'],pageType:'checkout',
  });
  const methods=await sdk.findEligibleMethods({currencyCode:'USD'});
  const callbacks={
    async onApprove({orderId}){
      try{approvedView(await api('/api/approve',{orderId}));}
      catch(e){text(e.message);ui.recipient.disabled=false;}
    },
    onCancel(){text('Checkout canceled. Nothing was charged.');ui.recipient.disabled=false;},
    onError(){text('PayPal checkout couldn’t open. Nothing was charged.');ui.recipient.disabled=false;},
  };
  const connect=(kind,create)=>{
    if(!methods.isEligible(kind))return false;
    const session=create();
    const button=ui[kind];
    button.hidden=false;
    button.addEventListener('click',async()=>{
      if(!valid()||ui.recipient.disabled)return;
      text('');
      try{await session.start({presentationMode:'auto'},createOrder());}
      catch(e){text(e.message||'Couldn’t start checkout.');ui.recipient.disabled=false;}
    });
    return true;
  };
  const paypal=connect('paypal',()=>sdk.createPayPalOneTimePaymentSession(callbacks));
  const venmo=connect('venmo',()=>sdk.createVenmoOneTimePaymentSession(callbacks));
  orderReady=paypal||venmo;
  if(!orderReady)text('PayPal and Venmo aren’t available in this browser.');
  update();
}
start().catch(e=>text(e.message||'Checkout isn’t available.'));
