# NeuroNotify Enterprise Integration Guide

## Three Integration Models

```
MODEL A: Server-Side API          MODEL B: Android SDK         MODEL C: OEM Integration
─────────────────────────         ────────────────────         ─────────────────────
Your Backend → Our API → FCM      SDK inside your app          SDK in the OS layer

Best for:                         Best for:                    Best for:
- Apps with backend               - Apps wanting on-device     - Phone manufacturers
- Cross-platform (iOS+Android)    - Privacy-first apps         - Custom ROM makers
- No app update needed            - Offline capability         - Launcher apps
- Fastest integration             - Full agent access          - Wearable OS
```

---

## MODEL A: Server-Side API (Recommended for most enterprises)

Your backend calls our API BEFORE sending a push notification.
No SDK in the app. Works across Android + iOS instantly.

### Step 1: Get API Key

```
Sign up at https://dashboard.neuronotify.ai
Create project → Get API key: nn_live_xxxxx
```

### Step 2: Call the Decision API

```python
# Python — Uber's backend before sending a push notification

import requests

response = requests.post(
    "https://api.neuronotify.ai/v1/decide",
    headers={
        "X-API-Key": "nn_live_xxxxx",
        "Content-Type": "application/json"
    },
    json={
        "notification": {
            "id": "uber_ride_12345",
            "appId": "com.ubercab",
            "appName": "Uber",
            "title": "Your driver is arriving in 5 minutes",
            "body": "Driver Rajesh is on the way in a White Swift Dzire",
            "category": "ride_status",
            "userId": "user_abc123",
            "sender": "uber_rides"
        },
        "context": {
            "locationType": "work",
            "country": "IN",
            "weatherCondition": "rainy",
            "temperature": 28,
            "inMeeting": false,
            "userMode": "normal"
        },
        "brandConfig": {
            "name": "Uber",
            "personality": "casual, reliable, young",
            "language": "hinglish",
            "humor": 0.6,
            "useEmojis": true,
            "festivalCalendar": "INDIA"
        }
    }
)

decision = response.json()
```

### Response:

```json
{
    "notificationId": "uber_ride_12345",
    "action": "DELIVER",
    "priority": "HIGH",
    "rewrittenTitle": "Rajesh aa raha hai! 🚗",
    "rewrittenBody": "Baarish mein bhi 5 min — White Swift Dzire. Umbrella ready?",
    "originalTitle": "Your driver is arriving in 5 minutes",
    "originalBody": "Driver Rajesh is on the way in a White Swift Dzire",
    "toneApplied": "warm_playful_hinglish",
    "contextualEmoji": "🌧️",
    "seasonalTag": "monsoon",
    "culturalReference": null,
    "intent": "transactional",
    "requiresResponse": false,
    "reasoning": "Active ride — always deliver. Monsoon + Hinglish preference applied.",
    "confidence": 0.94,
    "processedInMs": 320,
    "modelUsed": "gemini-1.5-flash"
}
```

### Step 3: Use the Decision

```python
if decision["action"] == "DELIVER":
    send_push(
        user_id="user_abc123",
        title=decision["rewrittenTitle"],    # Use rewritten text
        body=decision["rewrittenBody"],
        priority=decision["priority"]
    )
elif decision["action"] == "DELAY":
    schedule_push(
        user_id="user_abc123",
        title=decision["rewrittenTitle"],
        body=decision["rewrittenBody"],
        deliver_at=decision["delayUntilMs"]
    )
# SILENCE and DISCARD → don't send at all
```

### Step 4: Record Feedback (Closes the Learning Loop)

```python
# When user interacts with the notification
requests.post(
    "https://api.neuronotify.ai/v1/feedback",
    headers={"X-API-Key": "nn_live_xxxxx"},
    json={
        "notificationId": "uber_ride_12345",
        "action": "OPENED",
        "responseTimeMs": 3200
    }
)
```

---

## MODEL B: Android SDK (Drop-in Library)

### Step 1: Add Dependency

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("com.neuronotify:sdk:1.0.0")
}
```

### Step 2: Initialize (Application.kt or MainActivity.kt)

```kotlin
// Uber's Application.kt
class UberApp : Application() {
    lateinit var neuro: NeuroNotifySDK

    override fun onCreate() {
        super.onCreate()

        neuro = NeuroNotifySDK.init("nn_live_xxxxx") {
            brand("Uber", "casual, reliable, young")
            festivalCalendar(FestivalCalendar.INDIA)
            language("hinglish")
            humor(0.6f)
            useEmojis(true)
            culturalReferences(true)

            // Per-notification type tone rules
            notificationTones(mapOf(
                "ride_confirmed"    to ToneRule(humor = 0.6f, warmth = 0.8f),
                "driver_arriving"   to ToneRule(humor = 0.5f, warmth = 0.7f),
                "ride_cancelled"    to ToneRule(humor = 0.0f, warmth = 0.9f), // never funny
                "payment_success"   to ToneRule(humor = 0.3f, warmth = 0.5f),
                "promo_offer"       to ToneRule(humor = 0.9f, warmth = 0.4f)  // go wild
            ))

            // Safety: never joke about these
            neverJokeAbout(listOf("accident", "safety", "sos", "payment_failed", "cancelled"))

            // Custom rules alongside AI
            customRules(listOf(
                CustomRule(
                    name = "always_deliver_ride_status",
                    condition = "category == 'ride_status'",
                    action = "DELIVER",
                    priority = "HIGH"
                ),
                CustomRule(
                    name = "silence_promos_at_night",
                    condition = "category == 'promotional' AND hour >= 22",
                    action = "SILENCE"
                )
            ))

            // Webhook for real-time events
            webhook("https://uber-internal.com/neuronotify/events")
        }
    }
}
```

### Step 3: Use Before Showing Notifications

```kotlin
// In Uber's NotificationHandler.kt
class UberNotificationHandler {

    suspend fun handleIncomingNotification(data: Map<String, String>) {
        val neuro = (application as UberApp).neuro

        val notification = NotificationInput(
            id = data["notification_id"]!!,
            appId = "com.ubercab",
            appName = "Uber",
            title = data["title"]!!,
            body = data["body"]!!,
            category = data["category"],
            userId = getCurrentUserId()
        )

        // Provide whatever context you have
        val context = ContextInput(
            locationType = LocationTracker.getCurrentType(), // "home", "work"
            inMeeting = CalendarHelper.isInMeeting(),
            activity = ActivityTracker.getCurrentActivity()   // "still", "driving"
        )

        // Get AI decision
        val decision = neuro.decide(notification, context)

        when (decision.action) {
            DecisionAction.DELIVER -> {
                showNotification(
                    title = decision.rewrittenTitle,    // AI-rewritten
                    body = decision.rewrittenBody,
                    priority = decision.priority
                )
            }
            DecisionAction.DELAY -> {
                scheduleNotification(
                    title = decision.rewrittenTitle,
                    body = decision.rewrittenBody,
                    deliverAt = decision.delayUntilMs!!
                )
            }
            DecisionAction.SILENCE -> { /* Store but don't show */ }
            DecisionAction.DISCARD -> { /* Drop completely */ }
            DecisionAction.BATCH -> {
                addToDigest(decision) // Will be shown in next digest
            }
        }

        // Record feedback when user interacts
        NotificationTracker.onInteraction { action, responseTime ->
            neuro.recordFeedback(
                notificationId = notification.id,
                action = action,
                responseTimeMs = responseTime
            )
        }
    }
}
```

### Step 4: Smart Replies (Messaging Apps)

```kotlin
// In WhatsApp-like app's notification handler
val replies = neuro.generateReplies(notification, context)

// replies = [
//   SmartReplyResult("Haan, aa raha hoon!", "hinglish", "🏃", 0.85, "evening_casual"),
//   SmartReplyResult("On my way, 10 min", "en", null, 0.82, "quick_response"),
//   SmartReplyResult("Can't come today", "en", null, 0.70, "polite_decline")
// ]

// Add as notification action buttons
val builder = NotificationCompat.Builder(context, channelId)
for (reply in replies) {
    builder.addAction(createReplyAction(reply.text, reply.emoji))
}
```

### Step 5: Daily Digest

```kotlin
// Triggered by WorkManager at 8 PM daily
val todayNotifications = getAllTodayNotifications()
val digest = neuro.generateDigest(todayNotifications, currentContext)

// digest.story = "Busy Monday! 47 notifications, NeuroNotify silenced 23.
//                 Saved you ~12 minutes. Top app: WhatsApp (18 messages).
//                 Highlight: ₹5000 from Rahul on GPay."

showDigestNotification(digest)
```

### Step 6: Analytics Dashboard

```kotlin
// In your admin panel or dashboard
val analytics = neuro.getAnalytics("com.ubercab", periodDays = 30)

// analytics.openRate = 0.67
// analytics.optimalSendHours = [9, 12, 18]
// analytics.worstSendHours = [2, 3, 4, 14]
// analytics.fatigueScore = 0.23
// analytics.tonePerformance = [
//   TonePerformance("funny_hinglish", openRate=0.78, sampleSize=1200),
//   TonePerformance("professional", openRate=0.52, sampleSize=800)
// ]
```

---

## MODEL C: OEM / OS-Level Integration

For phone manufacturers (Samsung, Xiaomi, OnePlus) or launcher apps.

### Architecture

```
┌────────────────────────────────────────┐
│           Phone OS / Launcher          │
│                                        │
│  ┌──────────────────────────────────┐  │
│  │     NeuroNotify OEM SDK          │  │
│  │                                  │  │
│  │  NotificationListenerService     │  │
│  │         ↓                        │  │
│  │  NeuroNotify Engine              │  │
│  │  (all 9 context providers)       │  │
│  │  (all 7 agents)                  │  │
│  │  (tone engine)                   │  │
│  │         ↓                        │  │
│  │  Custom Notification Center      │  │
│  │  (replaces system notification   │  │
│  │   shade with AI-ranked view)     │  │
│  └──────────────────────────────────┘  │
│                                        │
│  Every app's notifications go through  │
│  the engine. No app integration needed.│
└────────────────────────────────────────┘
```

### OEM Integration Code

```kotlin
// Samsung's custom NotificationListenerService
class SmartNotificationService : NotificationListenerService() {

    @Inject lateinit var neuroEngine: NeuroNotifySDK

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val notification = NotificationInput(
            id = "${sbn.packageName}:${sbn.id}",
            appId = sbn.packageName,
            appName = getAppName(sbn.packageName),
            title = sbn.notification.extras.getString("android.title") ?: "",
            body = sbn.notification.extras.getString("android.text") ?: "",
            category = sbn.notification.category
        )

        scope.launch {
            val decision = neuroEngine.decide(notification, getDeviceContext())

            when (decision.action) {
                DecisionAction.DELIVER -> {
                    // Replace original notification with AI-enhanced version
                    cancelNotification(sbn.key)
                    renderEnhancedNotification(decision)
                }
                DecisionAction.DELAY -> {
                    cancelNotification(sbn.key)
                    scheduleDelivery(decision)
                }
                DecisionAction.SILENCE -> {
                    cancelNotification(sbn.key)
                    storeInDigest(decision)
                }
                DecisionAction.DISCARD -> {
                    cancelNotification(sbn.key)
                }
            }
        }
    }
}
```

---

## REST API Reference

### Base URL: `https://api.neuronotify.ai`

### Authentication
All requests require `X-API-Key` header.

### Endpoints

| Method | Endpoint | Description | Rate Limit |
|--------|----------|-------------|------------|
| POST | `/v1/decide` | Single notification decision | 1000/min |
| POST | `/v1/decide/batch` | Batch decisions (up to 50) | 100/min |
| POST | `/v1/feedback` | Record user feedback | 5000/min |
| POST | `/v1/replies` | Generate smart replies | 200/min |
| POST | `/v1/digest` | Generate digest summary | 50/min |
| GET | `/v1/analytics/:appId` | Get app analytics | 10/min |
| GET | `/v1/profile/:userId` | Get user profile | 100/min |
| GET | `/v1/health` | API health check | Unlimited |

### Error Responses

```json
{
    "error": {
        "code": "RATE_LIMITED",
        "message": "Rate limit exceeded. Retry after 30 seconds.",
        "retryAfterMs": 30000
    }
}
```

| Code | HTTP | Description |
|------|------|-------------|
| `INVALID_API_KEY` | 401 | Bad or missing API key |
| `RATE_LIMITED` | 429 | Too many requests |
| `INVALID_REQUEST` | 400 | Malformed request body |
| `QUOTA_EXCEEDED` | 402 | Monthly quota used up |
| `SERVER_ERROR` | 500 | Internal error (auto-retried) |

---

## Industry-Specific Integration Examples

### Ride-Hailing (Uber, Rapido, Ola)

```python
# Ride status notifications — always deliver, context-aware tone
decision = neuro.decide({
    "notification": {
        "id": "ride_456",
        "title": "Your driver is arriving in 5 minutes",
        "category": "ride_status"
    },
    "context": {
        "weatherCondition": "rainy",
        "country": "IN"
    }
})
# Result: "Rajesh baarish mein bhi aa raha hai! 5 min 🌧️"

# Promotional — respect user's time
decision = neuro.decide({
    "notification": {
        "id": "promo_789",
        "title": "50% off your next ride!",
        "category": "promotional"
    },
    "context": {
        "userMode": "sleep",
        "recentDismissRate": 0.8
    }
})
# Result: action=SILENCE (user sleeping + high dismiss rate)
```

### Food Delivery (Swiggy, Zomato)

```python
# Order status — context-aware
decision = neuro.decide({
    "notification": {
        "id": "order_123",
        "title": "Your order has been picked up",
        "body": "Biryani House. ETA 25 min",
        "category": "order_status"
    },
    "context": {
        "weatherCondition": "rainy",
        "temperature": 28
    }
})
# Monsoon: "Biryani baarish mein on its way! 25 min — chai ready? 🌧️"
# Summer: "Biryani racing through the heat! 25 min. Stay cool 🥵"
# Diwali: "Diwali feast incoming! 25 min from Biryani House 🪔"
```

### Payments (GPay, PhonePe)

```python
# Financial — NEVER funny, always critical
decision = neuro.decide({
    "notification": {
        "id": "txn_001",
        "title": "₹45,000 debited",
        "body": "From A/c XX4521",
        "category": "financial"
    }
})
# Result: action=DELIVER, priority=CRITICAL
# Title: "⚠️ ₹45,000 Debited"
# Body: "From A/c XX4521. If unauthorized, call bank immediately."
# toneApplied: "clear_and_direct" (NEVER funny for financial)
```

### Enterprise Chat (Slack, Teams)

```python
# Work messages — context-aware delays
decision = neuro.decide({
    "notification": {
        "id": "slack_msg_99",
        "title": "#general: 15 new messages",
        "category": "messaging"
    },
    "context": {
        "inMeeting": true,
        "meetingTitle": "Sprint Planning",
        "meetingEndsAt": 1714050000000
    }
})
# Result: action=DELAY, delayUntilMs=1714050000000
# "15 messages in #general — delivering after Sprint Planning"

# Smart replies for DMs
replies = neuro.generate_replies({
    "notification": {
        "title": "Boss: Can you send the report?",
        "category": "messaging"
    },
    "context": {
        "userMode": "normal",
        "country": "IN"
    }
})
# replies: [
#   "Sure, sending in 10 minutes",
#   "It's ready, sharing now",
#   "Can I send it by EOD?"
# ]
```

---

## Webhook Events

Enterprises can receive real-time events via webhook:

```json
POST https://your-backend.com/neuronotify/events

{
    "event": "decision.made",
    "timestamp": 1714050000000,
    "data": {
        "notificationId": "ride_456",
        "action": "DELIVER",
        "toneApplied": "warm_playful_hinglish",
        "confidence": 0.94,
        "processedInMs": 320
    }
}
```

| Event | When |
|-------|------|
| `decision.made` | Engine makes a decision |
| `feedback.received` | User feedback recorded |
| `pattern.detected` | Cross-app pattern found |
| `profile.updated` | User profile rebuilt |
| `digest.generated` | Digest story created |
| `anomaly.detected` | Unusual notification pattern (storm, spike) |

---

## Pricing

| Tier | Decisions/month | Price | Features |
|------|----------------|-------|----------|
| Free | 10,000 | $0 | Basic decisions, 1 LLM |
| Starter | 100,000 | $49/mo | + Tone, grouping, analytics |
| Growth | 1,000,000 | $299/mo | + Rules, agents, smart replies |
| Enterprise | Unlimited | Custom | + On-prem, SLA, dedicated model |
| OEM | Per-device | $0.02-0.10/device/mo | Full OS-level SDK |
