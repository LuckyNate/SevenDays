import {createServer} from 'node:http';
import {createHash,randomBytes,timingSafeEqual} from 'node:crypto';
import {readFile} from 'node:fs/promises';
import {resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {DatabaseSync} from 'node:sqlite';

const price='0.99', currency='USD';
const appOrigin='https://appassets.androidplatform.net';
const tokenPattern=/^[a-f0-9]{64}$/;
const hash=s=>createHash('sha256').update(s).digest('hex');
const error=(status,message)=>Object.assign(new Error(message),{status});

export function paypalSandbox(clientId,clientSecret){
  let access,expires=0;
  return async (method,path,options={})=>{
    const base='https://api-m.sandbox.paypal.com';
    if(!access||Date.now()>=expires){
      const auth=await fetch(base+'/v1/oauth2/token',{
        method:'POST',
        headers:{authorization:'Basic '+Buffer.from(clientId+':'+clientSecret).toString('base64'),
          'content-type':'application/x-www-form-urlencoded'},
        body:'grant_type=client_credentials',signal:AbortSignal.timeout(15_000),
      });
      if(!auth.ok)throw error(502,'PayPal sandbox could not authenticate.');
      const data=await auth.json();
      access=data.access_token; expires=Date.now()+Math.max(0,data.expires_in-30)*1000;
    }
    const response=await fetch(base+path,{
      method,headers:{authorization:'Bearer '+access,'content-type':'application/json',
        ...(options.requestId?{'paypal-request-id':options.requestId}:{}),
        prefer:'return=representation'},
      body:options.body===undefined?undefined:JSON.stringify(options.body),
      signal:AbortSignal.timeout(15_000),
    });
    if(!response.ok)throw error(502,'PayPal sandbox did not complete this request.');
    return response.json();
  };
}

export function giftServer({origin,clientId,dbPath,paypal,now=Date.now}){
  const db=new DatabaseSync(dbPath);
  db.exec(`CREATE TABLE IF NOT EXISTS gifts(
    buyer TEXT PRIMARY KEY, claim TEXT UNIQUE NOT NULL, recipient TEXT NOT NULL,
    channel TEXT NOT NULL, deadline INTEGER NOT NULL, order_id TEXT,
    state TEXT NOT NULL, paid_at INTEGER, redeemed INTEGER NOT NULL DEFAULT 0
  )`);
  const get=db.prepare('SELECT * FROM gifts WHERE buyer=?');
  const getClaim=db.prepare('SELECT * FROM gifts WHERE claim=?');
  const working=new Set();
  async function exclusive(key,task){
    if(working.has(key))throw error(409,'This gift is already being processed.');
    working.add(key);
    try{return await task();}finally{working.delete(key);}
  }

  const pages={
    '/checkout': ['text/html; charset=utf-8','checkout.html'],
    '/checkout.js': ['application/javascript; charset=utf-8','checkout.js'],
    '/checkout.css': ['text/css; charset=utf-8','checkout.css'],
  };
  const json=(res,code,body)=>{
    res.writeHead(code,{'content-type':'application/json; charset=utf-8'});
    res.end(JSON.stringify(body));
  };
  function linkStatus(row){
    if(!row)return {state:'new'};
    return {state:row.state, paidAt:row.paid_at, channel:row.channel,
      ...(row.state==='approved'||row.state==='paid'?{link:origin+'/g/'+row.claim}:{})};
  }
  async function body(req){
    let data='';
    for await(const chunk of req){
      data+=chunk;
      if(data.length>4096)throw error(413,'Request is too large.');
    }
    try{return JSON.parse(data||'{}');}catch{throw error(400,'Invalid request.');}
  }
  function buyer(req){
    const value=req.headers.authorization?.replace(/^Bearer /,'')||'';
    if(!tokenPattern.test(value))throw error(401,'This checkout link is invalid.');
    return hash(value);
  }
  function normalized(channel,address){
    if(typeof address!=='string')throw error(400,'Choose a recipient first.');
    if(channel==='sms'){
      const number=address.trim().replace(/[\s().-]/g,'');
      if(/^\+?[0-9]{7,15}$/.test(number))return number;
    }
    if(channel==='email'){
      const email=address.trim().toLowerCase();
      if(email.length<=254&&/^[^\s@\r\n]+@[^\s@\r\n]+\.[^\s@\r\n]+$/.test(email))return email;
    }
    throw error(400,'Enter a valid phone number or email address.');
  }
  function matches(expected,actual){
    return timingSafeEqual(Buffer.from(expected,'hex'),Buffer.from(actual,'hex'));
  }
  function verifyOrder(order,row){
    const units=order.purchase_units;
    const amount=units?.[0]?.amount;
    if(order.id!==row.order_id||units?.length!==1||amount?.value!==price||
       amount.currency_code!==currency||units[0].custom_id!==row.claim){
      throw error(502,'PayPal returned an order that doesn’t match this gift.');
    }
  }
  async function route(req,res){
    const path=new URL(req.url,'http://localhost').pathname;
    res.setHeader('Cache-Control','no-store');
    res.setHeader('Referrer-Policy','no-referrer');
    res.setHeader('X-Content-Type-Options','nosniff');
    const caller=req.headers.origin;
    if(caller===appOrigin||caller===origin){
      res.setHeader('Access-Control-Allow-Origin',caller);
      res.setHeader('Vary','Origin');
    }
    if(req.method==='OPTIONS'&&path.startsWith('/api/')){
      res.writeHead(204,{'Access-Control-Allow-Methods':'GET, POST, OPTIONS',
        'Access-Control-Allow-Headers':'Authorization, Content-Type'});return res.end();
    }
    if(req.method==='GET'&&Object.hasOwn(pages,path)){
      const [type,file]=pages[path];
      res.writeHead(200,{'content-type':type});
      return res.end(await readFile(new URL(file,import.meta.url)));
    }
    if(req.method==='GET'&&path==='/api/config')return json(res,200,{clientId,sandbox:true});
    if(req.method==='GET'&&path==='/api/status'){
      const row=get.get(buyer(req));
      // The buyer session ID is secret. Its status, unlike an approval callback, is authoritative.
      return json(res,row?200:404,linkStatus(row));
    }
    if(req.method==='POST'&&path==='/api/order'){
      const id=buyer(req);
      const {channel,address,deadline}=await body(req);
      const recipient=normalized(channel,address);
      if(!Number.isSafeInteger(deadline)||deadline<=now()||deadline>now()+605_100_000){
        throw error(409,'The countdown is no longer eligible for a gift.');
      }
      return exclusive(id,async()=>{
        let row=get.get(id);
        if(!row){
          const claim=randomBytes(32).toString('hex');
          db.prepare('INSERT INTO gifts(buyer,claim,recipient,channel,deadline,state) VALUES(?,?,?,?,?,?)')
            .run(id,claim,hash(claim+':'+recipient),channel,deadline,'created');
          row=get.get(id);
        }
        if(row.channel!==channel||row.deadline!==deadline||
          !matches(row.recipient,hash(row.claim+':'+recipient))){
          throw error(409,'This checkout is already attached to a different recipient.');
        }
        if(row.state==='paid')throw error(409,'This gift has already been purchased.');
        if(!row.order_id){
          const order=await paypal('POST','/v2/checkout/orders',{
            requestId:'create-'+id.slice(0,32),
            body:{intent:'CAPTURE',purchase_units:[{description:'SevenDays gift',custom_id:row.claim,
              amount:{value:price,currency_code:currency}}]},
          });
          if(!/^[A-Z0-9-]{6,40}$/i.test(order.id||''))throw error(502,'PayPal didn’t return a valid order.');
          db.prepare('UPDATE gifts SET order_id=? WHERE buyer=?').run(order.id,id);
          row=get.get(id);
        }
        return json(res,200,{orderId:row.order_id});
      });
    }
    if(req.method==='POST'&&path==='/api/approve'){
      const id=buyer(req), {orderId}=await body(req);
      return exclusive(id,async()=>{
        const row=get.get(id);
        if(!row?.order_id||row.order_id!==orderId)throw error(404,'Order not found.');
        if(row.state==='paid'||row.state==='approved')return json(res,200,linkStatus(row));
        if(row.deadline<=now())throw error(409,'The countdown has already expired.');
        const order=await paypal('GET','/v2/checkout/orders/'+row.order_id);
        verifyOrder(order,row);
        if(order.status!=='APPROVED')throw error(409,'The buyer has not approved this payment.');
        db.prepare("UPDATE gifts SET state='approved' WHERE buyer=?").run(id);
        return json(res,200,linkStatus(get.get(id)));
      });
    }
    if(req.method==='POST'&&path==='/api/capture'){
      const id=buyer(req);
      return exclusive(id,async()=>{
        const row=get.get(id);
        if(row?.state==='paid')return json(res,200,linkStatus(row));
        if(!row?.order_id||!['approved','capture_pending'].includes(row.state)){
          throw error(409,'Approve the purchase before sending the gift.');
        }
        let order;
        if(row.deadline<=now()){
          // Recover a completed capture after a lost response, but never initiate one after zero.
          if(row.state!=='capture_pending')throw error(409,'The countdown has already expired.');
          order=await paypal('GET','/v2/checkout/orders/'+row.order_id);
          if(order.status!=='COMPLETED')throw error(409,'The countdown has already expired.');
        }else{
          db.prepare("UPDATE gifts SET state='capture_pending' WHERE buyer=?").run(id);
          try{
            order=await paypal('POST','/v2/checkout/orders/'+row.order_id+'/capture',
              {requestId:'capture-'+id.slice(0,32),body:{}});
          }catch{
            order=await paypal('GET','/v2/checkout/orders/'+row.order_id);
          }
        }
        if(order.id!==row.order_id||order.purchase_units?.length!==1){
          throw error(502,'PayPal returned an order that doesn’t match this gift.');
        }
        const capture=order.purchase_units[0].payments?.captures?.[0];
        if(order.status!=='COMPLETED'||capture?.status!=='COMPLETED'||
          capture.amount?.value!==price||capture.amount?.currency_code!==currency){
          throw error(409,'Payment has not cleared. Your timer is still running.');
        }
        const paidAt=Date.parse(capture.create_time);
        if(!Number.isSafeInteger(paidAt))throw error(502,'PayPal did not report the payment time.');
        db.prepare("UPDATE gifts SET state='paid',paid_at=? WHERE buyer=?").run(paidAt,id);
        return json(res,200,linkStatus(get.get(id)));
      });
    }
    const claimPath=/^\/g\/([a-f0-9]{64})$/.exec(path);
    if(claimPath&&['GET','HEAD','POST'].includes(req.method)){
      const row=getClaim.get(claimPath[1]);
      if(!row){res.writeHead(404);return res.end('Gift not found.');}
      res.setHeader('Content-Type','text/html; charset=utf-8');
      res.setHeader('Content-Security-Policy',"default-src 'none'; form-action 'self'; frame-ancestors 'none'");
      const page=inner=>'<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>A gift from Prankdom</title>'+inner+'</html>';
      if(row.state!=='paid')return res.end(page('<h1>Your gift isn’t ready yet.</h1><p>Come back after the purchase clears.</p>'));
      if(req.method==='POST'){
        const changed=db.prepare('UPDATE gifts SET redeemed=1 WHERE claim=? AND redeemed=0').run(row.claim);
        return res.end(page(changed.changes===1?
          '<h1>Gift redeemed</h1><p>This was a SevenDays sandbox gift. The Android install and activation handoff is not enabled yet.</p>':
          '<h1>This gift has already been redeemed.</h1>'));
      }
      return res.end(page(row.redeemed?'<h1>This gift has already been redeemed.</h1>':
        '<h1>You’ve been sent a gift.</h1><form method="post"><button>Redeem your gift</button></form>'));
    }
    res.writeHead(404);res.end('Not found.');
  }

  const server=createServer((req,res)=>route(req,res).catch(e=>{
    if(res.headersSent){res.end();return;}
    json(res,e.status||503,{error:e.status?e.message:'Checkout is temporarily unavailable.'});
  }));
  server.on('close',()=>db.close());
  return server;
}

if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  const {PAYPAL_SANDBOX_CLIENT_ID:clientId,PAYPAL_SANDBOX_CLIENT_SECRET:secret,
    GIFT_ORIGIN:origin,GIFT_DB='seven-days-gifts.sqlite',PORT='8080'}=process.env;
  if(!clientId||!secret||!origin||
      !/^(https:\/\/[a-z0-9.-]+(?::[0-9]+)?|http:\/\/localhost:[0-9]+)$/i.test(origin)){
    throw Error('Set PAYPAL_SANDBOX_CLIENT_ID, PAYPAL_SANDBOX_CLIENT_SECRET and GIFT_ORIGIN.');
  }
  giftServer({origin,clientId,dbPath:GIFT_DB,paypal:paypalSandbox(clientId,secret)})
    .listen(Number(PORT),()=>console.log('SevenDays sandbox checkout is listening.'));
}
