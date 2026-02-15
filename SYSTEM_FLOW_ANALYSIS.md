# E-Commerce Distributed System - Flow Analysis

## 📋 System Overview

This is a **microservices-based e-commerce system** with two independent services that communicate through multiple channels:
- **Service-to-Service Communication**: Using Feign (HTTP REST calls)  
- **Asynchronous Events**: Using Apache Kafka with publish-subscribe pattern
- **Data Persistence**: Multiple database types (PostgreSQL, MongoDB, MySQL)
- **Caching**: Redis for performance optimization
- **Security**: JWT-based authentication and role-based authorization

---

## 🏗️ Architecture Diagram

```
┌─────────────────────────────────────────────────────────────────┐
│                        Client Applications                       │
└────────────┬──────────────────────────────────────────────────┬──┘
             │                                                    │
             ▼                                                    ▼
┌──────────────────────────────────┐     ┌──────────────────────────────┐
│   USER-AUTH SERVICE (8081)       │     │  PRODUCT-CATALOG (8080)      │
│    e-com-user-auth              │     │    e-com-product-catalog     │
├──────────────────────────────────┤     ├──────────────────────────────┤
│  • User Registration             │     │  • Product Management        │
│  • User Login (JWT generation)   │     │  • Review Management         │
│  • User Profile Lookup           │     │  • Redis Caching             │
│  • Consumer: Review Events       │     │  • Kafka Event Publisher     │
├──────────────────────────────────┤     ├──────────────────────────────┤
│  Database: PostgreSQL/MySQL      │     │  Databases:                  │
│  Port: 5432 / 3306               │     │  • PostgreSQL (products)     │
└────────────┬─────────────────────┘     │  • MongoDB (reviews)         │
             │                           │  • Redis Cache               │
             │ ◄──────Feign (REST)─────  └────────┬─────────────────────┘
             │          HTTP API                  │
             │                                    │
             │  ◄──────────Kafka Message Bus─────-┤
             │  (Review Events - Async Messaging) │
             │                                    │
      ┌──────▼──────────────┐        ┌──────────--▼───────┐
      │   MySQL/PostgreSQL  │        │   PostgreSQL       │
      │   users_db          │        │   product_db       │
      │   Port: 3306/5432   │        │   Port: 5432       │
      └─────────────────────┘        └────────────────────┘
             (User Data)                  (Product Data)
                                    ┌─────────────────────┐
                                    │   MongoDB           │
                                    │   product_reviews   │
                                    │   Port: 27017       │
                                    └─────────────────────┘
                                    (Review Documents)

      ┌──────────────────────────────────────────┐
      │         Apache Kafka (9092/2181)         │
      │    • Zookeeper (Orchestration)           │
      │    • Kafka Broker (Message Queue)        │
      │    • Topic: review-added-events          │
      └──────────────────────────────────────────┘

      ┌──────────────────────────────────────────┐
      │         Redis Cache (6379)               │
      │    • TTL: 60 seconds                     │
      │    • Cache Key: products:{id}            │
      └──────────────────────────────────────────┘
```

---

## 🔐 SERVICE 1: USER AUTHENTICATION SERVICE (e-com-user-auth)

### 📍 Port: 8081
### 🗄️ Database: PostgreSQL / MySQL (3306)
### Role: Authentication & Authorization Hub

### Key Components:

#### **1. AuthController** - `/api/auth`
Handles user authentication operations

**Endpoint: `POST /api/auth/register`**
- Input: `RegisterRequest { username, password, email }`
- Process:
  1. Check if username already exists
  2. Hash the password using bcrypt
  3. Create new User entity
  4. Assign default role: `ROLE_USER`
  5. Save to database
- Output: Success message (HTTP 200 or error if user exists)
- Database: User table in PostgreSQL

**Endpoint: `POST /api/auth/login`**
- Input: `LoginRequest { username, password }`
- Process:
  1. Validate username/password against database
  2. If valid, load UserDetails
  3. Generate JWT token using JwtUtil
  4. JWT includes: userId, roles, username, expiry (3600 seconds)
  5. Return token to client
- Output: `JwtResponse { token }`
- Security: Password compared with bcrypt hash

#### **2. UserController** - `/api/users`
Provides user information API

**Endpoint: `GET /api/users/{userId}`**
- Input: userId (path parameter)
- Process:
  1. Query database for User by ID
  2. Convert to UserDto (excluding password)
  3. Return user info: id, username, email
- Output: `UserDto { id, username, email }` or 404 Not Found
- Used By: Product-Catalog service (via Feign) to validate review users

#### **3. User Model**
```
User Table Structure:
┌─────────────────────────────────┐
│ users (PostgreSQL)              │
├─────────────────────────────────┤
│ id (BIGINT, Primary Key)        │
│ username (VARCHAR, UNIQUE)      │
│ email (VARCHAR)                 │
│ password (VARCHAR, Hashed)      │
│ roles (Multiple via JoinTable)  │
└─────────────────────────────────┘

Related Table: user_roles
┌──────────────────────────────────┐
│ user_roles                       │
├──────────────────────────────────┤
│ user_id (FK)                     │
│ role (VARCHAR) - e.g., ROLE_USER │
└──────────────────────────────────┘
```

#### **4. ReviewEventConsumer** - Kafka Listener
Listens for review events from Product Service

```
Topic: review-added-events
Group ID: user-service-group
Method: consumeReviewAddedEvent()
- Receives: ReviewAddedEvent message from Kafka
- Current Action: Logs the event
- Purpose: Can be extended for:
  * Sending notifications to users
  * Updating user review statistics
  * Analytics tracking
```

#### **5. JWT Security Flow**
- Secret Key: `your_jwt_secret_key` (should be environment variable)
- Expiration: 3600 seconds (1 hour)
- Algorithm: HS512 (HMAC SHA-512)
- Claims: userId, roles, username

---

## 📦 SERVICE 2: PRODUCT CATALOG SERVICE (e-com-product-catalog)

### 📍 Port: 8080
### 🗄️ Databases:
- PostgreSQL (5432) - Products
- MongoDB (27017) - Reviews
- Redis (6379) - Cache
### Role: Product Management & Review System

### Key Components:

#### **1. ProductController** - `/api/products`
Manages product data

**Endpoint: `GET /api/products`**
- Input: None
- Process:
  1. Query all products from ProductRepository
  2. Return full list
- Output: `List<Product>`
- Auth: Public (no authorization required)
- Cache: Not cached (retrieves all)

**Endpoint: `GET /api/products/{productId}`**
- Input: productId (path parameter)
- Process:
  1. Check Redis cache for `products:{productId}`
  2. If cache hit → return cached Product
  3. If cache miss → query database
  4. Cache the result (TTL: 60 seconds)
- Output: `Product` or 404 Not Found
- Cache Key: `products:{id}`
- Auth: Public

**Endpoint: `POST /api/products`** ⭐ Admin Only
- Input: `Product { name, description, price, category }`
- Process:
  1. Verify JWT token is valid
  2. Check user has `ROLE_ADMIN`
  3. Save new product to PostgreSQL
  4. Update cache: `@CachePut` on saved product
- Output: `Product` with generated ID (HTTP 201)
- Auth: Requires `ROLE_ADMIN`

**Endpoint: `PUT /api/products/{productId}`** ⭐ Admin Only
- Input: productId, `Product` object
- Process:
  1. Validate JWT and ADMIN role
  2. Check if product exists
  3. Update product in PostgreSQL
  4. Invalidate and update cache
- Output: Updated `Product` or 404
- Auth: Requires `ROLE_ADMIN`

**Endpoint: `DELETE /api/products/{productId}`** ⭐ Admin Only
- Input: productId
- Process:
  1. Validate JWT and ADMIN role
  2. Delete from database
  3. Remove from cache: `@CacheEvict`
- Output: 204 No Content
- Auth: Requires `ROLE_ADMIN`

#### **2. Product Model**
```
Product Table Structure (PostgreSQL):
┌─────────────────────────────────┐
│ products                        │
├─────────────────────────────────┤
│ id (BIGINT, Primary Key, Auto)  │
│ name (VARCHAR)                  │
│ description (TEXT)              │
│ price (DOUBLE)                  │
│ category (VARCHAR)              │
└─────────────────────────────────┘
```

#### **3. ReviewController** - `/api/reviews`
Manages product reviews

**Endpoint: `GET /api/reviews/product/{productId}`**
- Input: productId
- Process:
  1. Query MongoDB for reviews with matching productId
  2. Return all reviews
- Output: `List<Review>`
- Database: MongoDB document collection
- Auth: Public

**Endpoint: `POST /api/reviews`** ⭐ User/Admin Only
- Input: `Review { productId, userId, comment, rating }`
- Process:
  1. Validate JWT token exists
  2. Check user has `ROLE_USER` or `ROLE_ADMIN`
  3. Call UserServiceClient (Feign) to verify userId exists
  4. If user not found → throw IllegalArgumentException
  5. Set reviewDate to current LocalDateTime
  6. Save review to MongoDB
  7. **Publish ReviewAddedEvent to Kafka** (topic: review-added-events)
  8. Return saved Review
- Output: `Review` with generated ID
- Auth: Requires `ROLE_USER` or `ROLE_ADMIN`

#### **4. Review Model**
```
MongoDB Document Structure:
┌──────────────────────────────────────┐
│ reviews (MongoDB Collection)          │
├──────────────────────────────────────┤
│ _id (String, MongoDB ObjectId)       │
│ productId (Long)                     │
│ userId (Long)                        │
│ comment (String)                     │
│ rating (Integer, 1-5)                │
│ reviewDate (LocalDateTime)           │
└──────────────────────────────────────┘
```

#### **5. ReviewService**
Core review business logic

- **getReviewsByProductId(productId)**
  - Queries MongoDB for all reviews with matching productId
  - Returns `List<Review>`

- **addReview(review)**
  - Validates user exists via UserServiceClient Feign call
  - Sets reviewDate = now()
  - Saves to MongoDB
  - Publishes event to Kafka
  - Returns saved review

#### **6. ReviewAddedEvent Model**
```
Kafka Event Structure (Published to 'review-added-events' topic):
┌────────────────────────────────────────┐
│ ReviewAddedEvent                       │
├────────────────────────────────────────┤
│ reviewId (String) - MongoDB _id        │
│ productId (Long)                       │
│ userId (Long)                          │
│ rating (Integer)                       │
│ comment (String)                       │
│ reviewDate (LocalDateTime)             │
└────────────────────────────────────────┘
```

#### **7. UserServiceClient (Feign)**
Service-to-service communication

```
@FeignClient(name = "user-service", url = "http://localhost:8081/")
Interface for calling User Service

Method: getUserById(userId)
- Makes HTTP GET request to: http://localhost:8081/api/users/{userId}
- Returns: UserDto or throws exception if user not found
- Used in: ReviewService.addReview() to validate user
- Timeout: 5000ms for connect, 5000ms for read
```

#### **8. Caching Strategy**
Using Spring Data Redis with TTL

```
Cache Configuration:
- Type: Redis
- TTL (Time To Live): 60 seconds
- Cache Name: "products"
- Key Format: products:{id}

Annotations Used:
@Cacheable - Get from cache or load from DB
@CachePut - Always execute and update cache
@CacheEvict - Remove from cache

Example Cache Life:
1. User requests GET /api/products/1
2. Cache miss → Query PostgreSQL
3. Store in Redis with key "products:1"
4. Set TTL to 60 seconds
5. Next request within 60s returns from cache
6. After 60s → Redis evicts, next request queries DB
```

---

## 🔄 COMPLETE END-TO-END FLOWS

### FLOW 1: User Registration and Login

```
┌─────────────────────────────────────────────────────────────────┐
│ FLOW 1: User Registration                                       │
└─────────────────────────────────────────────────────────────────┘

Step 1: User Sends Data
  Client → POST /api/auth/register
           { username: "john", password: "pass123", email: "john@email.com" }

Step 2: User Service Validation
  AuthController receives request
  └─ Check if username exists in PostgreSQL
     └─ If exists → Return "Username already exists" (HTTP 400)
     └─ If not exists → Continue to Step 3

Step 3: Password Hashing & User Creation
  PasswordEncoder (bcrypt) hashes password
  └─ Original: "pass123"
  └─ Hashed: "$2a$10$xyz..." (irreversible)
  
  Create User entity:
  ┌────────────────────────────────────┐
  │ id: null (auto-generated)          │
  │ username: "john"                   │
  │ email: "john@email.com"            │
  │ password: "$2a$10$xyz..."          │
  │ roles: ["ROLE_USER"]               │
  └────────────────────────────────────┘

Step 4: Database Persistence
  Save to PostgreSQL users table
  └─ Generates id = 101
  └─ Inserts row with all data
  └─ Also creates entry in user_roles table

Step 5: Response to Client
  AuthController → HTTP 200 OK
  { message: "User registered successfully" }

---

┌─────────────────────────────────────────────────────────────────┐
│ FLOW 2: User Login                                              │
└─────────────────────────────────────────────────────────────────┘

Step 1: Client Sends Credentials
  Client → POST /api/auth/login
           { username: "john", password: "pass123" }

Step 2: Authentication
  AuthenticationManager validates:
  └─ Query PostgreSQL for user with username "john"
     └─ User found with id=101, hashed_password="$2a$10$xyz..."
  
  └─ Compare submitted password "pass123" with stored hash
     └─ BCryptPasswordEncoder.matches() → TRUE ✓

Step 3: Load User Details
  UserDetailsService.loadUserByUsername("john")
  └─ Query PostgreSQL
     └─ id: 101
     └─ username: "john"
     └─ password: "$2a$10$xyz..."
     └─ roles: ["ROLE_USER"]
  
  └─ Create UserDetails object with authorities = [ROLE_USER]

Step 4: JWT Token Generation
  JwtUtil.generateToken(userDetails)
  └─ Claims:
     ├─ sub (subject): "john"
     ├─ userId: 101
     ├─ roles: ["ROLE_USER"]
     ├─ iat (issued at): 1708108800
     ├─ exp (expiration): 1708112400 (current time + 3600 seconds)
     └─ algorithm: HS512
  
  └─ Token Example:
     eyJhbGciOiJIUzUxMiIsInR5cCI6IkpXVCJ9.
     eyJzdWIiOiJqb2huIiwidXNlcklkIjoxMDEsInJvbGVzIjpbIlJPTEVfVVNFUiJdLCJleHAiOjE3MDgxMTI0MDB9.
     xyz123abc...

Step 5: Response to Client
  AuthController → HTTP 200 OK
  { token: "eyJhbGc..." }

Step 6: Client Usage of Token
  Client stores token (localStorage/sessionStorage)
  └─ All subsequent requests include:
     Header: Authorization: Bearer eyJhbGc...
     
  └─ Product Service JWT Filter validates:
     ├─ Token signature is valid (matches secret key)
     ├─ Token not expired
     ├─ Extract userId and roles from claims
     └─ Attach to request context for authorization checks
```

---

### FLOW 3: Get Products (with Caching)

```
┌─────────────────────────────────────────────────────────────────┐
│ FLOW 3: Get Single Product with Redis Caching                   │
└─────────────────────────────────────────────────────────────────┘

SCENARIO A: First Request (Cache Miss)
───────────────────────────────────────

Step 1: Client Request
  Client → GET /api/products/1
  Header: Authorization: Bearer eyJhbGc...

Step 2: Product Controller
  ProductController.getProductById(1)
  └─ JWT Filter validates token ✓
     └─ Spring Security allows request to proceed

Step 3: Service Layer (Cache Check)
  ProductService.getProductById(1)
  @Cacheable(value = "products", key = "#id")
  └─ Check Redis for key "products:1"
     └─ Key not found → CACHE MISS ✗

Step 4: Database Query
  ProductRepository.findById(1)
  └─ Query PostgreSQL:
     SELECT * FROM products WHERE id = 1
     └─ Returns:
        ┌─────────────────────────────────┐
        │ id: 1                           │
        │ name: "Laptop"                  │
        │ description: "High-performance" │
        │ price: 999.99                   │
        │ category: "Electronics"         │
        └─────────────────────────────────┘

Step 5: Cache Storage
  Redis stores with TTL:
  ┌──────────────────────────────────────┐
  │ KEY: "products:1"                    │
  │ VALUE: Product object (JSON)         │
  │ EXPIRY: 60 seconds                   │
  └──────────────────────────────────────┘

Step 6: Response to Client
  ProductController → HTTP 200 OK
  { id: 1, name: "Laptop", price: 999.99, ... }

Total Time: ~50ms (database query)

───────────────────────────────────────

SCENARIO B: Second Request within 60 seconds (Cache Hit)
─────────────────────────────────────────────────────

Step 1: Client Request (15 seconds later)
  Client → GET /api/products/1
  Header: Authorization: Bearer eyJhbGc...

Step 2: Product Controller
  ProductController.getProductById(1)

Step 3: Service Layer (Cache Check)
  ProductService.getProductById(1)
  @Cacheable(value = "products", key = "#id")
  └─ Check Redis for key "products:1"
     └─ Key found! CACHE HIT ✓
     └─ Return cached Product object immediately
     └─ Database query SKIPPED ⏭️

Step 4: Response to Client
  ProductController → HTTP 200 OK
  { id: 1, name: "Laptop", price: 999.99, ... }
  (same data as before)

Total Time: ~2ms (Redis lookup only)

───────────────────────────────────────

SCENARIO C: Request after 60 seconds (Cache Expired)
──────────────────────────────────

Step 1: Client Request (65 seconds after first request)
  Client → GET /api/products/1

Step 2: Product Controller
  ProductController.getProductById(1)

Step 3: Service Layer (Cache Check)
  ProductService.getProductById(1)
  @Cacheable(value = "products", key = "#id")
  └─ Check Redis for key "products:1"
     └─ Key expired and removed by Redis
     └─ Key not found → CACHE MISS ✗

Step 4: Database Query
  ProductRepository.findById(1)
  └─ Query PostgreSQL (same as Step 4 in Scenario A)

Step 5: Cache Update & Response
  (Same as Scenario A - cache renewed)
```

---

### FLOW 4: Add Product Review & Event Publishing

```
┌─────────────────────────────────────────────────────────────────┐
│ FLOW 4: Add Product Review (with Kafka Event Publishing)        │
└─────────────────────────────────────────────────────────────────┘

Step 1: Client Request
  Client → POST /api/reviews
           Bearer Token: eyJhbGc...
           Body: {
             productId: 1,
             userId: 101,
             rating: 5,
             comment: "Great laptop!"
           }

Step 2: JWT Authentication & Authorization
  JwtAuthenticationFilter
  └─ Extract JWT from Authorization header
  └─ Validate signature matches secret key ✓
  └─ Check expiration time (token not expired) ✓
  └─ Extract userId: 101, roles: ["ROLE_USER"]
  └─ Attach to SecurityContext

Step 3: Authorization Check
  @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
  └─ User has ROLE_USER ✓
  └─ Authorization passed, proceed to endpoint

Step 4: Review Controller
  ReiewController.addReview(reviewData)
  └─ Calls ReviewService.addReview(reviewData)

Step 5: User Validation (Inter-Service Call)
  ReviewService.addReview()
  └─ Call UserServiceClient.getUserById(101)
  
  Feign Client executes:
  └─ Makes HTTP GET request:
     GET http://localhost:8081/api/users/101
     └─ Connected to User Service on port 8081
  
  └─ User Service responds:
     { id: 101, username: "john", email: "john@email.com" }
  
  └─ User found ✓ Continue
  └─ If user not found → Throw exception, return HTTP 400

Step 6: Set Review Metadata
  review.setReviewDate(LocalDateTime.now())
  └─ Current timestamp: 2026-02-15T10:30:45.123

Step 7: Save Review to MongoDB
  reviewRepository.save(review)
  └─ MongoDB generates ObjectId: "65c1a2b3c4d5e6f7g8h9i0j1"
  
  └─ Document saved to MongoDB:
     {
       "_id": "65c1a2b3c4d5e6f7g8h9i0j1",
       "productId": 1,
       "userId": 101,
       "rating": 5,
       "comment": "Great laptop!",
       "reviewDate": "2026-02-15T10:30:45.123"
     }

Step 8: Create Kafka Event
  ReviewAddedEvent event = new ReviewAddedEvent(
    "65c1a2b3c4d5e6f7g8h9i0j1",  // reviewId
    1,                            // productId
    101,                          // userId
    5,                            // rating
    "Great laptop!",              // comment
    LocalDateTime.now()           // reviewDate
  )

Step 9: Publish to Kafka (Asynchronous)
  kafkaTemplate.send(
    "review-added-events",  // topic name
    event                   // message payload
  )
  
  └─ Kafka Message Structure:
     ┌────────────────────────────────────────┐
     │ Topic: review-added-events             │
     │ Key: null (random partition)           │
     │ Value: {                               │
     │   reviewId: "65c1a...",                │
     │   productId: 1,                        │
     │   userId: 101,                         │
     │   rating: 5,                           │
     │   comment: "Great laptop!",            │
     │   reviewDate: "2026-02-15T10:30:45"    │
     │ }                                      │
     │ Partition: 0 (single partition topic)  │
     │ Offset: 45 (next sequential message)   │
     └────────────────────────────────────────┘

Step 10: Return Response to Client
  ReviewController → HTTP 200 OK
  {
    "id": "65c1a2b3c4d5e6f7g8h9i0j1",
    "productId": 1,
    "userId": 101,
    "rating": 5,
    "comment": "Great laptop!",
    "reviewDate": "2026-02-15T10:30:45.123"
  }

Timeline:
┌────────────────────────────────────────────────────┐
│ T+0ms:   Review POST request arrives              │
│ T+5ms:   JWT validation complete                  │
│ T+10ms:  User Service HTTP call (Feign)           │
│ T+25ms:  User validation response received        │
│ T+30ms:  MongoDB save complete                    │
│ T+35ms:  Kafka publish (non-blocking) initiated   │
│ T+40ms:  HTTP 200 response sent to client         │
│ T+50ms:  Kafka confirms message received          │
│ T+100ms: User Service consumes event from Kafka   │
└────────────────────────────────────────────────────┘

Total Response Time: ~40ms (Kafka send is async)
```

---

### FLOW 5: User Service Consumes Review Event

```
┌─────────────────────────────────────────────────────────────────┐
│ FLOW 5: Review Event Consumption (Asynchronous)                 │
└─────────────────────────────────────────────────────────────────┘

Background: This happens AFTER Flow 4, asynchronously

Prerequisites:
  • Review event published to Kafka "review-added-events" topic
  • User Service has ReviewEventConsumer listening on this topic

Step 1: Message Published to Kafka
  Message arrives at Kafka broker
  └─ Topic: "review-added-events"
  └─ Offset: 45

Step 2: Consumer Polling
  ReviewEventConsumer polls Kafka topic periodically
  @KafkaListener(
    topics = "review-added-events",
    groupId = "user-service-group",
    containerFactory = "kafkaListenerContainerFactory"
  )

Step 3: Consumer Group Management
  Consumer Group: "user-service-group"
  └─ Kafka tracks offset position
  └─ Current offset: 44
  └─ Next available: 45 ✓

Step 4: Message Consumed
  Kafka delivers message to ReviewEventConsumer
  └─ Method: consumeReviewAddedEvent(reviewMessage)
  └─ Parameter receives:
     {
       "reviewId": "65c1a2b3c4d5e6f7g8h9i0j1",
       "productId": 1,
       "userId": 101,
       "rating": 5,
       "comment": "Great laptop!",
       "reviewDate": "2026-02-15T10:30:45.123"
     }

Step 5: Current Processing
  Current implementation:
  └─ System.out.println("Received Review Added Event: " + reviewMessage)
  └─ Logs: "Received Review Added Event: {...event data...}"

Step 6: Offset Commit (Auto)
  Spring Kafka auto-commits offset
  └─ Type: BATCH mode
  └─ Consumer group "user-service-group" offset → 45
  └─ Prevents re-processing same message

Step 7: Future Enhancements (Commented Ideas)
  Could implement:
  ├─ Send email notification to user
  ├─ Update user's review count statistics
  ├─ Trigger analytics pipeline
  ├─ Send SMS notification
  ├─ Update recommendation engine
  └─ Create user activity log

Failure Handling:
  If error occurs during consumption:
  └─ Exception thrown
  └─ Max retries: 3 (default)
  └─ After max retries: message moved to Dead Letter Topic
     (if configured)
```

---

### FLOW 6: Update Product (Admin Only)

```
┌─────────────────────────────────────────────────────────────────┐
│ FLOW 6: Admin Updates Product (with Cache Invalidation)         │
└─────────────────────────────────────────────────────────────────┘

Prerequisites:
  • User has ROLE_ADMIN (registered with admin role)
  • Product with id=1 exists and cached in Redis

Step 1: Admin Request
  Admin Client → PUT /api/products/1
                 Bearer Token: eyJhbGc... (ADMIN token)
                 Body: {
                   name: "Gaming Laptop Pro",
                   description: "Ultimate gaming beast",
                   price: 1299.99,
                   category: "Electronics"
                 }

Step 2: JWT Validation & Authorization
  JwtAuthenticationFilter
  └─ Token signature valid ✓
  └─ Token not expired ✓
  └─ Extract userId: 102, roles: ["ROLE_ADMIN"]
  
  @PreAuthorize("hasRole('ROLE_ADMIN')")
  └─ User has ROLE_ADMIN ✓
  └─ Authorization passed

Step 3: Product Service Update
  ProductService.updateProduct(1, productData)
  
  Step 3a: Existence Check
  └─ ProductRepository.existsById(1)
     └─ Query PostgreSQL
     └─ Product exists ✓
  
  Step 3b: Set ID
  └─ productData.setId(1)
  
  Step 3c: Database Update
  └─ ProductRepository.save(productData)
     └─ UPDATE products SET name='Gaming Laptop Pro',
                            description='Ultimate gaming beast',
                            price=1299.99,
                            category='Electronics'
                WHERE id=1

Step 4: Cache Update
  @CachePut(value = "products", key = "#product.id")
  └─ Delete old cache entry:
     Redis: DEL products:1
  
  └─ Store updated product:
     Redis: SET products:1 <updated_product_json>
            EX 60

Step 5: Response to Client
  ProductController → HTTP 200 OK
  {
    "id": 1,
    "name": "Gaming Laptop Pro",
    "description": "Ultimate gaming beast",
    "price": 1299.99,
    "category": "Electronics"
  }

Step 6: Subsequent Reads
  Next GET /api/products/1 (within 60s)
  └─ Returns updated product from cache
  └─ Users see changes immediately
```

---

### FLOW 7: Admin Creates Product

```
┌─────────────────────────────────────────────────────────────────┐
│ FLOW 7: Admin Creates New Product                               │
└─────────────────────────────────────────────────────────────────┘

Step 1: Request
  Admin → POST /api/products
          Bearer: eyJhbGc... (ROLE_ADMIN)
          Body: {
            name: "Desktop PC",
            description: "High-end workstation",
            price: 1999.99,
            category: "Computers"
          }

Step 2: Authorization
  JWT validation ✓
  @PreAuthorize("hasRole('ROLE_ADMIN')") ✓

Step 3: Save to Database
  ProductService.createProduct(product)
  @CachePut(value = "products", key = "#result.id")
  
  └─ ProductRepository.save(product)
     └─ INSERT INTO products (name, description, price, category)
        VALUES ('Desktop PC', 'High-end workstation', 1999.99, 'Computers')
     
     └─ PostgreSQL auto-generates id: 5
     
     └─ Result:
        {
          id: 5,
          name: "Desktop PC",
          description: "High-end workstation",
          price: 1999.99,
          category: "Computers"
        }

Step 4: Cache New Product
  Cache key: "products:5"
  Store in Redis with TTL 60s

Step 5: Response
  HTTP 201 Created
  Location: /api/products/5
  Body: { id: 5, name: "Desktop PC", ... }
```

---

## 📊 Data Flow Summary Table

| Operation | Service | Database | Cache | Kafka | Feign |
|-----------|---------|----------|-------|-------|-------|
| Register User | User-Auth | PostgreSQL ✓ | - | - | - |
| Login | User-Auth | PostgreSQL ✓ | - | - | - |
| Get All Products | Product | PostgreSQL ✓ | - | - | - |
| Get Product by ID | Product | PostgreSQL ✓ | Redis ✓ | - | - |
| Create Product (Admin) | Product | PostgreSQL ✓ | Redis ✓ | - | - |
| Update Product (Admin) | Product | PostgreSQL ✓ | Redis ✓ | - | - |
| Delete Product (Admin) | Product | PostgreSQL ✓ | Redis ✓ | - | - |
| Get Reviews | Product | MongoDB ✓ | - | - | - |
| Add Review (User) | Product | MongoDB ✓ | - | Kafka ✓ | User-Auth ✓ |
| Consume Review Event | User-Auth | - | - | Kafka ✓ | - |
| Verify User | User-Auth | PostgreSQL ✓ | - | - | - |

---

## 🔌 Port & Service Configuration

```
┌──────────────────────────────────────┐
│          SERVICE PORTS               │
├──────────────────────────────────────┤
│ User-Auth Service      : 8081        │
│ Product Service        : 8080        │
│ PostgreSQL (Product DB): 5432        │
│ PostgreSQL (User DB)   : 3306        │
│ MongoDB                : 27017       │
│ Redis                  : 6379        │
│ Kafka Broker           : 9092        │
│ Zookeeper              : 2181        │
└──────────────────────────────────────┘
```

---

## 🔐 Security & Authentication

### JWT Token Structure
```
Header: {
  "alg": "HS512",
  "typ": "JWT"
}

Payload: {
  "sub": "username",
  "userId": 101,
  "roles": ["ROLE_USER"],
  "iat": 1708108800,
  "exp": 1708112400
}

Signature: HMACSHA512(header + payload, secret_key)
```

### Role-Based Access Control (RBAC)
```
Public Endpoints (No Auth Required):
├─ GET /api/products (list all)
├─ GET /api/products/{id} (get single product)
└─ GET /api/reviews/product/{id} (list reviews)

Authenticated Endpoints (Any Role):
├─ POST /api/reviews (requires ROLE_USER or ROLE_ADMIN)

Admin-Only Endpoints:
├─ POST /api/products (requiresROLE_ADMIN)
├─ PUT /api/products/{id} (requires ROLE_ADMIN)
└─ DELETE /api/products/{id} (requires ROLE_ADMIN)

Auth Service Endpoints:
├─ POST /api/auth/register (public)
└─ POST /api/auth/login (public)
```

---

## 🏃 Key Patterns Used

1. **Service-to-Service Communication (Feign)**
   - Product Service calls User Service to validate users
   - HTTP REST call with timeout configuration

2. **Event-Driven Architecture (Kafka)**
   - Reviews trigger events to user service
   - Asynchronous, non-blocking
   - Enables loose coupling

3. **Caching Strategy**
   - Redis for frequently accessed products
   - TTL-based expiration
   - Update cache on CRUD operations

4. **Database Polyglot**
   - PostgreSQL: Relational data (products, users)
   - MongoDB: Document storage (reviews)
   - Redis: Caching layer

5. **JWT-Based Security**
   - Stateless authentication
   - Token contains user info and roles
   - Verified on each request

6. **Repository Pattern**
   - Data access abstraction
   - Custom queries possible
   - Easy to mock for testing

---

## 📝 Configuration Properties

### Product Service (8080)
```properties
Database: PostgreSQL - product_db
  URL: jdbc:postgresql://localhost:5432/product_db
  User: galvatron
  Password: Megatron#123

NoSQL: MongoDB - product_reviews_db
  URI: mongodb://localhost:27017/product_reviews_db

Cache: Redis
  Host: localhost:6379
  TTL: 60 seconds

Messaging: Kafka
  Bootstrap: localhost:9092

External Service: User Service
  URL: http://localhost:8081/

JWT Secret: your_jwt_secret_key
JWT Expiry: 3600 seconds
```

### User-Auth Service (8081)
```properties
Database: PostgreSQL/MySQL - user_db
  URL: jdbc:mysql://localhost:3306/user_db
  User: user
  Password: password

Messaging: Kafka
  Bootstrap: localhost:9092
  Consumer Group: user-service-group

JWT Secret: your_jwt_secret_key
JWT Expiry: 3600 seconds
```

---

## 🎯 System Benefits

✅ **Scalability**: Independent services can scale separately
✅ **Flexibility**: Different databases for different needs
✅ **Performance**: Caching and async messaging
✅ **Security**: JWT-based auth with role-based access
✅ **Resilience**: Service isolation prevents cascading failures
✅ **Loose Coupling**: Event-driven architecture reduces dependencies
✅ **Monitoring**: Each service/database can be monitored independently

---

## ⚠️ Current Limitations & TODOs

1. **No Service Discovery**: Hardcoded URLs (see TODO in UserServiceClient)
   - Should use Eureka or Consul for dynamic discovery

2. **No Circuit Breaker Pattern**: If User Service is down, review creation fails
   - Should implement Resilience4j or Hystrix

3. **No Distributed Transactions**: No saga pattern for multi-service updates

4. **Review Consumer**: Only logs events, no actual processing

5. **Error Handling**: Could be more comprehensive

6. **Monitoring**: No centralized logging or metrics collection

---

## 🚀 How to Run

```bash
# Start Docker containers with all services
docker-compose up -d

# Services are available at:
# - User-Auth Service: http://localhost:8081
# - Product Service: http://localhost:8080

# Swagger UI available at:
# - http://localhost:8080/swagger-ui.html (Product Service)
```

---

## 📚 References

- Spring Boot Documentation
- Spring Cloud OpenFeign
- Apache Kafka
- Redis Caching
- JWT (JSON Web Tokens)
- MongoDB Documentation
- PostgreSQL Documentation
