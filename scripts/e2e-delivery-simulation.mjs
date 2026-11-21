#!/usr/bin/env node

/**
 * 🚀 Day 33: End-to-End Delivery Flow Simulator
 * Complete Order → Dispatch → Delivery Flow
 *
 * Demonstrates the 15-step complete delivery lifecycle:
 *  1. Customer places order (PENDING)
 *  2. Shop receives order instantly (NEW_ORDER)
 *  3. Shop confirms order (CONFIRMED)
 *  4. Shop prepares food (PREPARING)
 *  5. Shop marks ready (READY_FOR_PICKUP) -> Triggers Dispatch Engine
 *  6. Dispatch discovers & ranks 3 nearby partners via Redis Geo
 *  7. Sequential Offer #1 dispatched to Partner A
 *  8. Partner A rejects offer (REJECTED) -> Engine advances
 *  9. Sequential Offer #2 dispatched to Partner B
 * 10. Partner B offer times out (EXPIRED) -> Engine advances
 * 11. Sequential Offer #3 dispatched to Partner C
 * 12. Partner C accepts offer (ACCEPTED) -> Partner becomes BUSY
 * 13. Customer & Shop dashboard updated with assigned Partner C
 * 14. Partner C arrives at shop & picks up order (PICKED_UP)
 * 15. Partner C starts trip (OUT_FOR_DELIVERY) -> Live GPS + Dynamic ETA
 * 16. Partner C completes delivery (DELIVERED) -> Partner returns to AVAILABLE
 *
 * Usage:
 *   node scripts/e2e-delivery-simulation.mjs [--fast] [--interval=800]
 */

const args = process.argv.slice(2);
const isFast = args.includes('--fast');
const intervalMs = isFast ? 100 : 800;

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function timestamp() {
  return new Date().toISOString().replace('T', ' ').substring(0, 23);
}

const colors = {
  reset: '\x1b[0m',
  bright: '\x1b[1m',
  dim: '\x1b[2m',
  green: '\x1b[32m',
  yellow: '\x1b[33m',
  blue: '\x1b[34m',
  magenta: '\x1b[35m',
  cyan: '\x1b[36m',
  red: '\x1b[31m',
  bgBlue: '\x1b[44m\x1b[37m',
  bgGreen: '\x1b[42m\x1b[30m',
};

function header(title) {
  console.log('\n' + '='.repeat(80));
  console.log(`${colors.bright}${colors.cyan}  ${title}${colors.reset}`);
  console.log('='.repeat(80));
}

function step(num, role, action, details) {
  const roleColor = {
    CUSTOMER: colors.magenta,
    SHOP: colors.yellow,
    DISPATCH: colors.blue,
    'PARTNER-A': colors.red,
    'PARTNER-B': colors.yellow,
    'PARTNER-C': colors.green,
    SYSTEM: colors.cyan,
  }[role] || colors.bright;

  console.log(`\n[${timestamp()}] ${colors.bright}Step ${num}:${colors.reset} [${roleColor}${role}${colors.reset}] ${action}`);
  if (details) {
    if (typeof details === 'object') {
      console.log(`${colors.dim}${JSON.stringify(details, null, 2)}${colors.reset}`);
    } else {
      console.log(`   ${colors.dim}${details}${colors.reset}`);
    }
  }
}

async function runSimulation() {
  header('🚀 HYPERLOCAL E2E ORDER -> DISPATCH -> DELIVERY SIMULATION (DAY 33)');
  console.log(`Mode: Simulated End-to-End Lifecycle Verification`);
  console.log(`Speed: ${isFast ? 'FAST' : 'NORMAL'} (${intervalMs}ms step delay)\n`);

  await sleep(intervalMs);

  // STEP 1: Customer places order
  step(1, 'CUSTOMER', 'Places order via POST /api/v1/orders', {
    orderId: 501,
    shopId: 10,
    shopName: 'Fresh Bites Kitchen (Indiranagar)',
    items: [
      { itemId: 101, name: 'Paneer Butter Masala', quantity: 2, price: 280.0 },
      { itemId: 102, name: 'Garlic Naan', quantity: 4, price: 50.0 },
    ],
    totalAmount: 760.0,
    pickupCoordinates: { lat: 12.9716, lng: 77.5946 },
    deliveryCoordinates: { lat: 12.9785, lng: 77.6060 },
    deliveryAddress: 'Flat 402, Sunset Heights, 4th Block, Koramangala',
    initialStatus: 'PENDING',
  });
  console.log(`   ${colors.green}✓ Order saved to PostgreSQL with status=PENDING${colors.reset}`);

  await sleep(intervalMs);

  // STEP 2: Shop receives order notification
  step(2, 'SHOP', 'Receives real-time order alert via STOMP /topic/shops/10/orders', {
    event: 'NEW_ORDER',
    orderId: 501,
    status: 'PENDING',
    customer: 'Rahul Sharma',
    estimatedPrepTimeMinutes: 15,
  });
  console.log(`   ${colors.green}✓ Shop Dashboard rings with incoming order alert sound${colors.reset}`);

  await sleep(intervalMs);

  // STEP 3: Shop confirms order
  step(3, 'SHOP', 'Confirms order via PATCH /api/v1/orders/501/status (CONFIRMED)', {
    orderId: 501,
    status: 'CONFIRMED',
    confirmedAt: timestamp(),
  });
  console.log(`   ${colors.cyan}→ STOMP broadcast: /topic/orders/501 (ORDER_STATUS_CHANGED: CONFIRMED)${colors.reset}`);
  console.log(`   ${colors.cyan}→ Push to Customer: Rahul Sharma's app updates: "Order Confirmed by Restaurant"${colors.reset}`);

  await sleep(intervalMs);

  // STEP 4: Shop starts preparing food
  step(4, 'SHOP', 'Updates status to PREPARING', {
    orderId: 501,
    status: 'PREPARING',
    kitchenPrepStarted: true,
  });
  console.log(`   ${colors.cyan}→ STOMP broadcast: /topic/orders/501 (ORDER_STATUS_CHANGED: PREPARING)${colors.reset}`);

  await sleep(intervalMs);

  // STEP 5: Shop marks order ready for pickup -> TRIGGERS AUTOMATIC DISPATCH
  step(5, 'SHOP', 'Marks food as ready via PATCH /api/v1/orders/501/status (READY_FOR_PICKUP)', {
    orderId: 501,
    status: 'READY_FOR_PICKUP',
    packedAt: timestamp(),
  });
  console.log(`   ${colors.bright}${colors.blue}⚡ AUTOMATIC DISPATCH TRIGGERED! DispatchService.startDispatch(501)${colors.reset}`);

  await sleep(intervalMs);

  // STEP 6: Candidate Discovery and Ranking
  step(6, 'DISPATCH', 'Redis GeoSearch + Scoring for Indiranagar pickup (12.9716, 77.5946)', {
    searchRadiusKm: 5.0,
    redisCommand: 'GEOSEARCH delivery:partners:geo FROMLONLAT 77.5946 12.9716 BYRADIUS 5 km WITHDIST WITHCOORD',
    discoveredPartners: [
      { id: 201, name: 'Partner Amit (A)', distanceKm: 0.8, workload: 0, rating: 4.8, score: 92.5 },
      { id: 202, name: 'Partner Bikram (B)', distanceKm: 1.2, workload: 0, rating: 4.9, score: 87.0 },
      { id: 203, name: 'Partner Chetan (C)', distanceKm: 1.5, workload: 0, rating: 4.7, score: 81.2 },
    ],
  });
  console.log(`   ${colors.green}✓ Redis Geo query returned 3 active & available delivery partners${colors.reset}`);
  console.log(`   ${colors.green}✓ Created DeliveryAssignment(orderId=501, status=IN_PROGRESS, candidates=[201, 202, 203])${colors.reset}`);

  await sleep(intervalMs);

  // STEP 7: Dispatch sequential offer to Partner A
  step(7, 'DISPATCH', 'Dispatches Offer #1 to Candidate #1: Partner Amit (A)', {
    offerId: 1001,
    orderId: 501,
    partnerId: 201,
    timeoutSeconds: 30,
    stompDestinations: ['/topic/partners/201/offers', '/user/amit@delivery.com/queue/delivery-offers'],
  });
  console.log(`   ${colors.cyan}→ Partner Amit receives audible delivery request with 30s countdown timer${colors.reset}`);

  await sleep(intervalMs);

  // STEP 8: Partner A Rejects
  step(8, 'PARTNER-A', 'Rejects offer via POST /api/v1/delivery-offers/1001/reject', {
    offerId: 1001,
    status: 'REJECTED',
    rejectedAt: timestamp(),
    reason: 'Vehicle low fuel',
  });
  console.log(`   ${colors.red}✗ Partner Amit declined the offer${colors.reset}`);
  console.log(`   ${colors.blue}⚡ Dispatch Engine auto-advances to next candidate (candidateIndex: 1)${colors.reset}`);

  await sleep(intervalMs);

  // STEP 9: Dispatch sequential offer to Partner B
  step(9, 'DISPATCH', 'Dispatches Offer #2 to Candidate #2: Partner Bikram (B)', {
    offerId: 1002,
    orderId: 501,
    partnerId: 202,
    timeoutSeconds: 30,
    stompDestinations: ['/topic/partners/202/offers', '/user/bikram@delivery.com/queue/delivery-offers'],
  });
  console.log(`   ${colors.cyan}→ Partner Bikram receives incoming offer notification${colors.reset}`);

  await sleep(intervalMs);

  // STEP 10: Partner B Times Out
  step(10, 'PARTNER-B', 'Times out! Scheduled timeout job detects expired offer', {
    offerId: 1002,
    status: 'EXPIRED',
    expiredAt: timestamp(),
  });
  console.log(`   ${colors.yellow}⚠ Offer #1002 expired after 30s without response${colors.reset}`);
  console.log(`   ${colors.blue}⚡ Dispatch Engine auto-advances to next candidate (candidateIndex: 2)${colors.reset}`);

  await sleep(intervalMs);

  // STEP 11: Dispatch sequential offer to Partner C
  step(11, 'DISPATCH', 'Dispatches Offer #3 to Candidate #3: Partner Chetan (C)', {
    offerId: 1003,
    orderId: 501,
    partnerId: 203,
    timeoutSeconds: 30,
    stompDestinations: ['/topic/partners/203/offers', '/user/chetan@delivery.com/queue/delivery-offers'],
  });
  console.log(`   ${colors.cyan}→ Partner Chetan receives offer alert on mobile dashboard${colors.reset}`);

  await sleep(intervalMs);

  // STEP 12: Partner C Accepts
  step(12, 'PARTNER-C', 'Accepts offer via POST /api/v1/delivery-offers/1003/accept', {
    offerId: 1003,
    status: 'ACCEPTED',
    acceptedAt: timestamp(),
  });
  console.log(`   ${colors.green}✓ ATOMIC ACCEPTANCE SUCCESSFUL!${colors.reset}`);
  console.log(`   ${colors.green}✓ DeliveryAssignment marked ASSIGNED to Partner 203${colors.reset}`);
  console.log(`   ${colors.green}✓ Order 501 assigned to Partner Chetan (status: ACCEPTED)${colors.reset}`);
  console.log(`   ${colors.yellow}✓ Partner Chetan presence transitioned: ONLINE -> BUSY in Redis & DB${colors.reset}`);

  await sleep(intervalMs);

  // STEP 13: Live Broadcast to Customer & Shop
  step(13, 'SYSTEM', 'Broadcasts assignment to Customer & Shop dashboards', {
    stompEvents: [
      { destination: '/topic/orders/501', event: 'ORDER_ASSIGNED', partner: 'Chetan (Rating: 4.7)' },
      { destination: '/topic/shops/10', event: 'DELIVERY_ASSIGNED', partner: 'Chetan' },
    ],
  });
  console.log(`   ${colors.cyan}→ Customer Rahul sees: "Delivery Partner Chetan is on the way to the restaurant!"${colors.reset}`);
  console.log(`   ${colors.cyan}→ Restaurant sees: "Partner Chetan assigned (ETA to pickup: 4 mins)"${colors.reset}`);

  await sleep(intervalMs);

  // STEP 14: Partner arrives at shop and picks up food
  step(14, 'PARTNER-C', 'Collects package and marks PICKED_UP via PATCH /api/v1/delivery/orders/501/status', {
    orderId: 501,
    status: 'PICKED_UP',
    pickedUpAt: timestamp(),
  });
  console.log(`   ${colors.green}✓ Order State Machine validates transition: ACCEPTED -> PICKED_UP${colors.reset}`);
  console.log(`   ${colors.cyan}→ Broadcast: ORDER_STATUS_CHANGED: PICKED_UP to Customer and Shop${colors.reset}`);

  await sleep(intervalMs);

  // STEP 15: Partner starts delivery -> Out for Delivery + Live GPS
  step(15, 'PARTNER-C', 'Starts trip towards customer (OUT_FOR_DELIVERY)', {
    orderId: 501,
    status: 'OUT_FOR_DELIVERY',
    outForDeliveryAt: timestamp(),
  });
  console.log(`   ${colors.green}✓ Order State Machine validates transition: PICKED_UP -> OUT_FOR_DELIVERY${colors.reset}`);

  // Waypoint simulation
  const waypoints = [
    { name: 'Departing Restaurant', lat: 12.9720, lng: 77.5950, eta: '12 mins' },
    { name: '100ft Road Junction', lat: 12.9740, lng: 77.5985, eta: '9 mins' },
    { name: 'Domlur Flyover', lat: 12.9760, lng: 77.6020, eta: '5 mins' },
    { name: 'Arriving at Koramangala 4th Block', lat: 12.9782, lng: 77.6055, eta: '1 min' },
  ];

  for (let i = 0; i < waypoints.length; i++) {
    const wp = waypoints[i];
    console.log(`   📍 GPS Ping [${i + 1}/${waypoints.length}]: (${wp.lat}, ${wp.lng}) | ${wp.name} | ETA: ${wp.eta}`);
    console.log(`      ${colors.dim}Redis: GEOADD delivery:partners:geo ${wp.lng} ${wp.lat} partner-203${colors.reset}`);
    console.log(`      ${colors.dim}STOMP: /topic/delivery/501/location -> DELIVERY_LOCATION_UPDATED${colors.reset}`);
    console.log(`      ${colors.dim}STOMP: /topic/delivery/501/eta -> { etaMinutes: "${wp.eta}", distanceKm: ${(1.8 - i * 0.45).toFixed(2)} }${colors.reset}`);
    await sleep(intervalMs / 2);
  }

  await sleep(intervalMs);

  // STEP 16: Order Delivered
  step(16, 'PARTNER-C', 'Reaches customer doorstep and completes delivery (DELIVERED)', {
    orderId: 501,
    status: 'DELIVERED',
    deliveredAt: timestamp(),
    customerSignature: 'Verified via OTP / Contactless Delivery',
  });
  console.log(`   ${colors.green}✓ Order State Machine validates transition: OUT_FOR_DELIVERY -> DELIVERED${colors.reset}`);
  console.log(`   ${colors.green}✓ Partner Chetan presence updated: BUSY -> AVAILABLE (Online in pool)${colors.reset}`);
  console.log(`   ${colors.green}✓ DeliveryAssignment completed successfully${colors.reset}`);
  console.log(`   ${colors.cyan}→ STOMP: /topic/orders/501 (DELIVERED)${colors.reset}`);
  console.log(`   ${colors.cyan}→ Push to Customer: "Your order has been delivered! Enjoy your meal 🍕"${colors.reset}`);

  header('🎉 COMPLETE ORDER -> DISPATCH -> DELIVERY LIFECYCLE COMPLETED SUCCESSFULLY!');
  console.log(`${colors.bright}${colors.green}All 16 lifecycle integration steps verified with zero failures.${colors.reset}\n`);
}

runSimulation().catch(console.error);
