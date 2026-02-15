# E-Commerce Distributed System - Data Flow Diagrams

## Detailed JSON Data Models & Examples

### 1. User Registration Data Flow

```json
REQUEST:
POST /api/auth/register
{
  "username": "john_doe",
  "password": "SecurePassword123!",
  "email": "john@example.com"
}

INTERNAL PROCESSING:
Step 1 - Username Validation Query:
{
  "query": "SELECT * FROM users WHERE username = ?",
  "params": ["john_doe"],
  "result": null  // User doesn't exist
}

Step 2 - Password Hashing:
{
  "original_password": "SecurePassword123!",
  "algorithm": "bcrypt",
  "hash_rounds": 10,
  "hashed_password": "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcg7b3XeKeUxWdeS86E36DvhKm"
}

Step 3 - User Persistence:
INSERT INTO users (username, email, password, created_at)
VALUES ('john_doe', 'john@example.com', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcg7b3XeKeUxWdeS86E36DvhKm', NOW())

Step 4 - Role Assignment:
INSERT INTO user_roles (user_id, role)
VALUES (101, 'ROLE_USER')

RESPONSE:
HTTP 200 OK
{
  "message": "User registered successfully"
}

DATABASE STATE:
users table:
{
  "id": 101,
  "username": "john_doe",
  "email": "john@example.com",
  "password": "$2a$10$...",
  "created_at": "2026-02-15T10:15:30.000Z"
}

user_roles table:
{
  "user_id": 101,
  "role": "ROLE_USER"
}
```

---

### 2. User Login & JWT Token Generation

```json
REQUEST:
POST /api/auth/login
{
  "username": "john_doe",
  "password": "SecurePassword123!"
}

INTERNAL PROCESSING:
Step 1 - Database Query:
{
  "query": "SELECT u.*, ur.role FROM users u LEFT JOIN user_roles ur ON u.id = ur.user_id WHERE u.username = ?",
  "params": ["john_doe"],
  "result": {
    "id": 101,
    "username": "john_doe",
    "email": "john@example.com",
    "password": "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcg7b3XeKeUxWdeS86E36DvhKm",
    "roles": ["ROLE_USER"]
  }
}

Step 2 - Password Verification:
{
  "submitted_password": "SecurePassword123!",
  "stored_hash": "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcg7b3XeKeUxWdeS86E36DvhKm",
  "bcrypt_matches": true,
  "status": "SUCCESS ✓"
}

Step 3 - JWT Token Generation:
{
  "algorithm": "HS512",
  "secret_key": "your_jwt_secret_key",
  "claims": {
    "sub": "john_doe",
    "userId": 101,
    "email": "john@example.com",
    "roles": ["ROLE_USER"],
    "iat": 1708108800,
    "exp": 1708112400
  }
}

Step 4 - Token Encoding:
{
  "header": "eyJhbGciOiJIUzUxMiIsInR5cCI6IkpXVCJ9",
  "payload": "eyJzdWIiOiJqb2huX2RvZSIsInVzZXJJZCI6MTAxLCJyb2xlcyI6WyJST0xFX1VTRVIiXSwiaWF0IjoxNzA4MTA4ODAwLCJleHAiOjE3MDgxMTI0MDB9",
  "signature": "xyz123abc..."
}

RESPONSE:
HTTP 200 OK
{
  "token": "eyJhbGciOiJIUzUxMiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJqb2huX2RvZSIsInVzZXJJZCI6MTAxLCJyb2xlcyI6WyJST0xFX1VTRVIiXSwiaWF0IjoxNzA4MTA4ODAwLCJleHAiOjE3MDgxMTI0MDB9.xyz123abc...",
  "tokenType": "Bearer",
  "expiresIn": 3600
}

TOKEN CLAIM STRUCTURE:
{
  "header": {
    "alg": "HS512",
    "typ": "JWT"
  },
  "payload": {
    "sub": "john_doe",
    "userId": 101,
    "email": "john@example.com",
    "roles": ["ROLE_USER"],
    "iat": 1708108800,       // Issued At: 2026-02-15T10:00:00Z
    "exp": 1708112400        // Expires At: 2026-02-15T11:00:00Z
  },
  "signature": "HMACSHA512(base64UrlEncode(header) + '.' + base64UrlEncode(payload), secret)"
}
```

---

### 3. Get Product with Cache

```json
========== FIRST REQUEST (Cache Miss) ==========

REQUEST:
GET /api/products/1
Header: Authorization: Bearer eyJhbGc...

CACHE CHECK:
{
  "cache_type": "Redis",
  "cache_key": "products:1",
  "cache_lookup": "GET products:1",
  "cache_hit": false,
  "status": "CACHE MISS ✗"
}

DATABASE QUERY:
{
  "query": "SELECT * FROM products WHERE id = 1",
  "query_time": "25ms",
  "result": {
    "id": 1,
    "name": "Laptop",
    "description": "High-performance laptop",
    "price": 999.99,
    "category": "Electronics"
  }
}

CACHE UPDATE:
{
  "command": "SET",
  "key": "products:1",
  "value": {
    "id": 1,
    "name": "Laptop",
    "description": "High-performance laptop",
    "price": 999.99,
    "category": "Electronics"
  },
  "ttl": 60,
  "ttl_unit": "seconds",
  "stored_at": "2026-02-15T10:30:00.000Z"
}

RESPONSE:
HTTP 200 OK
{
  "id": 1,
  "name": "Laptop",
  "description": "High-performance laptop",
  "price": 999.99,
  "category": "Electronics"
}

TOTAL RESPONSE TIME: ~50ms

========== SECOND REQUEST (Cache Hit - Within 60s) ==========

REQUEST:
GET /api/products/1
(15 seconds after first request)

CACHE CHECK:
{
  "cache_type": "Redis",
  "cache_key": "products:1",
  "cache_lookup": "GET products:1",
  "cache_hit": true,
  "status": "CACHE HIT ✓",
  "remaining_ttl": 45,
  "returned_from": "Redis"
}

DATABASE QUERY: SKIPPED (Not executed)

RESPONSE:
HTTP 200 OK
{
  "id": 1,
  "name": "Laptop",
  "description": "High-performance laptop",
  "price": 999.99,
  "category": "Electronics"
}

TOTAL RESPONSE TIME: ~2ms

========== THIRD REQUEST (Cache Expired - After 60s) ==========

REQUEST:
GET /api/products/1
(65 seconds after first request)

CACHE CHECK:
{
  "cache_type": "Redis",
  "cache_key": "products:1",
  "cache_lookup": "GET products:1",
  "cache_hit": false,
  "status": "CACHE EXPIRED ✗",
  "expired_at": "2026-02-15T10:31:00.000Z"
}

DATABASE QUERY:
{
  "query": "SELECT * FROM products WHERE id = 1",
  "query_time": "28ms",
  "result": {
    "id": 1,
    "name": "Laptop",
    "description": "High-performance laptop (updated)",
    "price": 1049.99,
    "category": "Electronics"
  }
}

CACHE UPDATE: (Same as first request)

RESPONSE:
HTTP 200 OK
{
  "id": 1,
  "name": "Laptop",
  "description": "High-performance laptop (updated)",
  "price": 1049.99,
  "category": "Electronics"
}

TOTAL RESPONSE TIME: ~55ms
```

---

### 4. Complete Review Creation Flow with Kafka Event

```json
========== REQUEST PHASE ==========

REQUEST:
POST /api/reviews
Header: Authorization: Bearer eyJhbGc... (userId: 101, roles: [ROLE_USER])
Content-Type: application/json
{
  "productId": 1,
  "userId": 101,
  "rating": 5,
  "comment": "Excellent laptop, very satisfied!"
}

========== AUTHENTICATION PHASE ==========

JWT VALIDATION:
{
  "token": "eyJhbGc...",
  "validation_steps": {
    "step_1_extract": {
      "status": "SUCCESS",
      "extracted_claims": {
        "sub": "john_doe",
        "userId": 101,
        "roles": ["ROLE_USER"],
        "exp": 1708112400
      }
    },
    "step_2_signature_verification": {
      "algorithm": "HS512",
      "secret_key_match": true,
      "status": "SUCCESS ✓"
    },
    "step_3_expiration_check": {
      "current_time": 1708111000,
      "token_expiry": 1708112400,
      "is_valid": true,
      "status": "SUCCESS ✓"
    }
  },
  "authenticated_user": {
    "userId": 101,
    "username": "john_doe",
    "roles": ["ROLE_USER"]
  }
}

AUTHORIZATION CHECK:
{
  "required_roles": ["USER", "ADMIN"],
  "user_roles": ["ROLE_USER"],
  "has_required_role": true,
  "authorization_status": "APPROVED ✓"
}

========== DATA VALIDATION PHASE ==========

USER EXISTENCE CHECK (via Feign/HTTP):
{
  "feign_client": "UserServiceClient",
  "method": "getUserById",
  "endpoint": "GET http://localhost:8081/api/users/101",
  "request": {
    "userId": 101
  },
  "response": {
    "status_code": 200,
    "body": {
      "id": 101,
      "username": "john_doe",
      "email": "john@example.com"
    }
  },
  "validation_result": "USER FOUND ✓"
}

========== DATABASE PERSISTENCE PHASE ==========

REVIEW OBJECT PREPARATION:
{
  "review_data": {
    "productId": 1,
    "userId": 101,
    "rating": 5,
    "comment": "Excellent laptop, very satisfied!",
    "reviewDate": "2026-02-15T10:35:20.123Z"
  }
}

MONGODB INSERT:
{
  "database": "MongoDB",
  "database_url": "mongodb://localhost:27017/product_reviews_db",
  "collection": "reviews",
  "operation": "INSERT",
  "document": {
    "_id": "65c1a2b3c4d5e6f7g8h9i0j1",
    "productId": 1,
    "userId": 101,
    "rating": 5,
    "comment": "Excellent laptop, very satisfied!",
    "reviewDate": "2026-02-15T10:35:20.123Z"
  },
  "insert_result": {
    "acknowledged": true,
    "insertedId": "65c1a2b3c4d5e6f7g8h9i0j1"
  }
}

========== EVENT PUBLISHING PHASE ==========

KAFKA EVENT CREATION:
{
  "event_type": "ReviewAddedEvent",
  "event_data": {
    "reviewId": "65c1a2b3c4d5e6f7g8h9i0j1",
    "productId": 1,
    "userId": 101,
    "rating": 5,
    "comment": "Excellent laptop, very satisfied!",
    "reviewDate": "2026-02-15T10:35:20.123Z"
  }
}

KAFKA PUBLISH:
{
  "kafka_broker": "localhost:9092",
  "topic": "review-added-events",
  "producer_config": {
    "bootstrap_servers": "localhost:9092",
    "key_serializer": "StringSerializer",
    "value_serializer": "StringSerializer"
  },
  "message_details": {
    "topic": "review-added-events",
    "key": null,
    "value": {
      "reviewId": "65c1a2b3c4d5e6f7g8h9i0j1",
      "productId": 1,
      "userId": 101,
      "rating": 5,
      "comment": "Excellent laptop, very satisfied!",
      "reviewDate": "2026-02-15T10:35:20.123Z"
    },
    "partition": 0,
    "offset": 45,
    "timestamp": 1708111320123,
    "publish_status": "SENT TO KAFKA ✓"
  },
  "response_from_kafka": {
    "status": "SUCCESS",
    "confirmation_time": "2026-02-15T10:35:20.167Z",
    "message_offsets": {
      "partition": 0,
      "offset": 45
    }
  }
}

========== RESPONSE PHASE ==========

HTTP RESPONSE:
{
  "status_code": 200,
  "status_text": "OK",
  "response_body": {
    "id": "65c1a2b3c4d5e6f7g8h9i0j1",
    "productId": 1,
    "userId": 101,
    "rating": 5,
    "comment": "Excellent laptop, very satisfied!",
    "reviewDate": "2026-02-15T10:35:20.123Z"
  },
  "response_time": "42ms"
}

========== TIMELINE ==========

Timeline of Events (Milliseconds):
T+0ms:   POST request received by ProductController
T+2ms:   JWT filter validation started
T+5ms:   JWT signature and expiration verified ✓
T+8ms:   Authorization check passed ✓
T+10ms:  ReviewService.addReview() called
T+12ms:  UserServiceClient.getUserById(101) initiated (HTTP Feign)
T+15ms:  HTTP request sent to User Service
T+28ms:  Response received from User Service (13ms network latency)
T+30ms:  User validation passed ✓
T+32ms:  Review date set to current timestamp
T+35ms:  MongoDB insert operation started
T+38ms:  MongoDB confirms insert, returns objectId
T+40ms:  ReviewAddedEvent object created
T+41ms:  KafkaTemplate.send() called (non-blocking)
T+42ms:  HTTP 200 OK response sent to client
T+50ms:  Kafka confirms message received and stored
T+52ms:  Offset committed to Kafka consumer group

========== ASYNCHRONOUS PHASE (After Response) ==========

USER SERVICE KAFKA CONSUMPTION:
{
  "consumer_details": {
    "service": "User-Auth Service",
    "listener_method": "ReviewEventConsumer.consumeReviewAddedEvent()",
    "kafka_topic": "review-added-events",
    "consumer_group": "user-service-group",
    "container_factory": "kafkaListenerContainerFactory"
  },
  "consumption_timeline": {
    "T+100ms": "Consumer polls Kafka at regular intervals",
    "T+105ms": "New message detected at offset 45",
    "T+110ms": "Message pulled and delivered to listener",
    "T+115ms": "ReviewEventConsumer.consumeReviewAddedEvent() executed",
    "T+120ms": "Log message printed: 'Received Review Added Event: {...}'",
    "T+125ms": "Offset auto-committed (offset = 46)",
    "status": "MESSAGE CONSUMED ✓"
  },
  "consumed_message": {
    "reviewId": "65c1a2b3c4d5e6f7g8h9i0j1",
    "productId": 1,
    "userId": 101,
    "rating": 5,
    "comment": "Excellent laptop, very satisfied!",
    "reviewDate": "2026-02-15T10:35:20.123Z"
  }
}
```

---

### 5. Create Product (Admin Only)

```json
REQUEST:
POST /api/products
Header: Authorization: Bearer eyJhbGc... (userId: 105, roles: [ROLE_ADMIN])
Content-Type: application/json
{
  "name": "Desktop PC",
  "description": "High-end workstation for professionals",
  "price": 1999.99,
  "category": "Computers"
}

AUTHENTICATION & AUTHORIZATION:
{
  "step_1_jwt_validation": {
    "token_valid": true,
    "user_id": 105,
    "username": "admin_user"
  },
  "step_2_role_check": {
    "required_role": "ROLE_ADMIN",
    "user_roles": ["ROLE_ADMIN"],
    "authorized": true
  }
}

DATABASE INSERTION:
{
  "operation": "INSERT",
  "table": "products",
  "sql": "INSERT INTO products (name, description, price, category) VALUES (?, ?, ?, ?)",
  "values": [
    "Desktop PC",
    "High-end workstation for professionals",
    1999.99,
    "Computers"
  ],
  "auto_generated_id": 5
}

CACHE UPDATE:
{
  "cache_operation": "@CachePut",
  "cache_key": "products:5",
  "cache_value": {
    "id": 5,
    "name": "Desktop PC",
    "description": "High-end workstation for professionals",
    "price": 1999.99,
    "category": "Computers"
  },
  "ttl_seconds": 60,
  "cache_set_time": "2026-02-15T10:40:00.000Z"
}

RESPONSE:
HTTP 201 Created
Location: /api/products/5
{
  "id": 5,
  "name": "Desktop PC",
  "description": "High-end workstation for professionals",
  "price": 1999.99,
  "category": "Computers"
}
```

---

### 6. Update Product (Admin Only)

```json
REQUEST:
PUT /api/products/1
Header: Authorization: Bearer eyJhbGc... (ROLE_ADMIN)
Content-Type: application/json
{
  "name": "Gaming Laptop Pro Max",
  "description": "Ultimate gaming machine",
  "price": 1399.99,
  "category": "Gaming Laptops"
}

PRE-UPDATE CACHE STATE:
{
  "cache_key": "products:1",
  "cached_value": {
    "id": 1,
    "name": "Laptop",
    "description": "High-performance laptop",
    "price": 999.99,
    "category": "Electronics"
  },
  "remaining_ttl": 30,
  "status": "CACHED"
}

AUTHORIZATION & VALIDATION:
{
  "jwt_valid": true,
  "user_role": "ROLE_ADMIN",
  "authorized": true,
  "product_exists": true
}

DATABASE UPDATE:
{
  "operation": "UPDATE",
  "table": "products",
  "sql": "UPDATE products SET name=?, description=?, price=?, category=? WHERE id=?",
  "values": [
    "Gaming Laptop Pro Max",
    "Ultimate gaming machine",
    1399.99,
    "Gaming Laptops",
    1
  ],
  "rows_affected": 1
}

CACHE INVALIDATION & UPDATE:
{
  "step_1_invalidate": {
    "cache_operation": "@CachePut (implicitly evicts first)",
    "cache_key": "products:1",
    "action": "DELETE"
  },
  "step_2_update": {
    "cache_operation": "@CachePut",
    "cache_key": "products:1",
    "new_value": {
      "id": 1,
      "name": "Gaming Laptop Pro Max",
      "description": "Ultimate gaming machine",
      "price": 1399.99,
      "category": "Gaming Laptops"
    },
    "new_ttl": 60,
    "action": "SET"
  }
}

RESPONSE:
HTTP 200 OK
{
  "id": 1,
  "name": "Gaming Laptop Pro Max",
  "description": "Ultimate gaming machine",
  "price": 1399.99,
  "category": "Gaming Laptops"
}

POST-UPDATE CACHE STATE:
{
  "cache_key": "products:1",
  "cached_value": {
    "id": 1,
    "name": "Gaming Laptop Pro Max",
    "description": "Ultimate gaming machine",
    "price": 1399.99,
    "category": "Gaming Laptops"
  },
  "ttl": 60,
  "status": "ACTIVE"
}
```

---

### 7. Delete Product (Admin Only)

```json
REQUEST:
DELETE /api/products/1
Header: Authorization: Bearer eyJhbGc... (ROLE_ADMIN)

AUTHORIZATION:
{
  "jwt_valid": true,
  "user_role": "ROLE_ADMIN",
  "authorized": true
}

PRODUCT EXISTENCE CHECK:
{
  "query": "SELECT EXISTS(SELECT 1 FROM products WHERE id = 1)",
  "product_exists": true
}

DATABASE DELETION:
{
  "operation": "DELETE",
  "table": "products",
  "sql": "DELETE FROM products WHERE id = ?",
  "where_id": 1,
  "rows_affected": 1
}

CACHE EVICTION:
{
  "cache_operation": "@CacheEvict",
  "cache_key": "products:1",
  "action": "DELETE",
  "status": "REMOVED FROM CACHE ✓"
}

RESPONSE:
HTTP 204 No Content
(Empty body)

RESULT:
{
  "product_deleted": true,
  "cache_cleared": true,
  "database_updated": true
}
```

---

### 8. Get Reviews by Product

```json
REQUEST:
GET /api/reviews/product/1
Header: Authorization: Bearer eyJhbGc...

QUERY EXECUTION:
{
  "database": "MongoDB",
  "collection": "reviews",
  "query": { "productId": 1 },
  "query_time": "15ms"
}

RESULTS FROM MONGODB:
[
  {
    "_id": "65c1a2b3c4d5e6f7g8h9i0j1",
    "productId": 1,
    "userId": 101,
    "rating": 5,
    "comment": "Excellent laptop, very satisfied!",
    "reviewDate": "2026-02-15T10:35:20.123Z"
  },
  {
    "_id": "65c1a2b3c4d5e6f7g8h9i0j2",
    "productId": 1,
    "userId": 102,
    "rating": 4,
    "comment": "Great value for money",
    "reviewDate": "2026-02-15T10:40:15.456Z"
  },
  {
    "_id": "65c1a2b3c4d5e6f7g8h9i0j3",
    "productId": 1,
    "userId": 103,
    "rating": 5,
    "comment": "Best laptop I've ever owned!",
    "reviewDate": "2026-02-15T10:45:30.789Z"
  }
]

RESPONSE:
HTTP 200 OK
[
  {
    "id": "65c1a2b3c4d5e6f7g8h9i0j1",
    "productId": 1,
    "userId": 101,
    "rating": 5,
    "comment": "Excellent laptop, very satisfied!",
    "reviewDate": "2026-02-15T10:35:20.123Z"
  },
  {
    "id": "65c1a2b3c4d5e6f7g8h9i0j2",
    "productId": 1,
    "userId": 102,
    "rating": 4,
    "comment": "Great value for money",
    "reviewDate": "2026-02-15T10:40:15.456Z"
  },
  {
    "id": "65c1a2b3c4d5e6f7g8h9i0j3",
    "productId": 1,
    "userId": 103,
    "rating": 5,
    "comment": "Best laptop I've ever owned!",
    "reviewDate": "2026-02-15T10:45:30.789Z"
  }
]

STATISTICS:
{
  "total_reviews": 3,
  "average_rating": 4.67,
  "rating_distribution": {
    "5_stars": 2,
    "4_stars": 1,
    "3_stars": 0,
    "2_stars": 0,
    "1_stars": 0
  }
}
```

---

### 9. Service-to-Service Call (Feign)

```json
SCENARIO: Product Service calls User Service

REQUEST (from Product Service to User Service):
{
  "feign_client": "UserServiceClient",
  "method": "getUserById",
  "type": "HTTP GET",
  "url": "http://localhost:8081/api/users/101",
  "headers": {
    "Accept": "application/json",
    "Content-Type": "application/json",
    "Connection": "close"
  },
  "timeout_config": {
    "connect_timeout_ms": 5000,
    "read_timeout_ms": 5000
  }
}

USER SERVICE PROCESSING:
{
  "received_request": {
    "endpoint": "GET /api/users/101",
    "timestamp": "2026-02-15T10:35:15.500Z"
  },
  "database_query": {
    "query": "SELECT id, username, email FROM users WHERE id = ?",
    "params": [101],
    "result": {
      "id": 101,
      "username": "john_doe",
      "email": "john@example.com"
    }
  },
  "response_prepared": {
    "status_code": 200,
    "body": {
      "id": 101,
      "username": "john_doe",
      "email": "john@example.com"
    }
  }
}

RESPONSE (back to Product Service):
{
  "status_code": 200,
  "headers": {
    "Content-Type": "application/json",
    "Content-Length": "67"
  },
  "body": {
    "id": 101,
    "username": "john_doe",
    "email": "john@example.com"
  },
  "response_time_ms": 25
}

PRODUCT SERVICE HANDLING:
{
  "response_received": true,
  "status_code": 200,
  "user_dto": {
    "id": 101,
    "username": "john_doe",
    "email": "john@example.com"
  },
  "validation_result": "USER FOUND ✓",
  "can_proceed": true
}

FAILURE SCENARIO (User Not Found):
{
  "user_service_response": {
    "status_code": 404,
    "body": null
  },
  "feign_exception": "FeignException.NotFound",
  "product_service_handling": {
    "error_message": "User not found with ID: 999",
    "exception_type": "IllegalArgumentException",
    "http_response_to_client": {
      "status_code": 400,
      "body": {
        "error": "User not found with ID: 999"
      }
    }
  }
}

TIMEOUT SCENARIO:
{
  "feign_exception": "FeignException.RetryableException",
  "connection_timeout_ms": 5000,
  "read_timeout_ms": 5000,
  "actual_timeout": 5001,
  "error": "Connect timed out",
  "product_service_handling": {
    "catch_exception": true,
    "http_response_to_client": {
      "status_code": 500,
      "body": {
        "error": "User Service unavailable"
      }
    }
  }
}
```

---

### 10. Kafka Message Flow

```json
REVIEW ADDED EVENT PUBLISHED:
{
  "topic": "review-added-events",
  "message": {
    "reviewId": "65c1a2b3c4d5e6f7g8h9i0j1",
    "productId": 1,
    "userId": 101,
    "rating": 5,
    "comment": "Excellent laptop!",
    "reviewDate": "2026-02-15T10:35:20.123Z"
  },
  "metadata": {
    "partition": 0,
    "offset": 45,
    "timestamp": 1708111320123,
    "key": null,
    "producer":"ProductService"
  }
}

KAFKA BROKER STATE:
{
  "topic_config": {
    "name": "review-added-events",
    "partitions": 1,
    "replication_factor": 1,
    "retention_ms": -1,
    "retention_bytes": -1
  },
  "partition_0": {
    "leader": "kafka:9092",
    "replicas": ["kafka:9092"],
    "isr": ["kafka:9092"],
    "messages": [
      {
        "offset": 0,
        "message": "First review event",
        "timestamp": 1708111000000
      },
      {
        "offset": 1,
        "message": "Second review event",
        "timestamp": 1708111100000
      },
      ... (many messages),
      {
        "offset": 45,
        "message": "Our review event",
        "timestamp": 1708111320123
      }
    ],
    "size_bytes": 45000
  }
}

CONSUMER GROUP STATE:
{
  "consumer_group": "user-service-group",
  "consumers": [
    {
      "consumer_id": "user-service-1",
      "subscribed_topics": ["review-added-events"],
      "assigned_partitions": [0],
      "current_offset": 44,
      "lag": 1,
      "status": "ACTIVE"
    }
  ],
  "committed_offsets": {
    "partition_0": 44
  }
}

CONSUMER POLLS AND RECEIVES MESSAGE:
{
  "poll_request": {
    "max_records": 500,
    "timeout_ms": 300000
  },
  "records_returned": 1,
  "records": [
    {
      "topic": "review-added-events",
      "partition": 0,
      "offset": 45,
      "timestamp": 1708111320123,
      "key": null,
      "value": {
        "reviewId": "65c1a2b3c4d5e6f7g8h9i0j1",
        "productId": 1,
        "userId": 101,
        "rating": 5,
        "comment": "Excellent laptop!",
        "reviewDate": "2026-02-15T10:35:20.123Z"
      }
    }
  ]
}

CONSUMER PROCESSING:
{
  "listener_invoked": "ReviewEventConsumer.consumeReviewAddedEvent()",
  "message_received": "Received Review Added Event: {reviewId: 65c1a2b3c4d5e6f7g8h9i0j1, productId: 1, ...}",
  "processing_result": "SUCCESS ✓",
  "processing_time_ms": 5
}

OFFSET COMMIT:
{
  "commit_type": "AUTO_COMMIT",
  "commit_interval_ms": 5000,
  "committed_offset": 45,
  "next_poll_fetch_from_offset": 46,
  "commit_status": "SUCCESS ✓"
}

CONSUMER GROUP FINAL STATE:
{
  "consumer_group": "user-service-group",
  "committed_offsets": {
    "partition_0": 45
  },
  "lag": 0,
  "status": "UP_TO_DATE"
}
```

---

### Performance Metrics Summary

```json
{
  "operation_response_times": {
    "get_all_products": {
      "min_ms": 15,
      "avg_ms": 45,
      "max_ms": 150,
      "notes": "No caching, depends on dataset size"
    },
    "get_product_by_id_cache_hit": {
      "min_ms": 1,
      "avg_ms": 2,
      "max_ms": 5,
      "notes": "Redis cache hit"
    },
    "get_product_by_id_cache_miss": {
      "min_ms": 20,
      "avg_ms": 50,
      "max_ms": 100,
      "notes": "Database query required"
    },
    "user_registration": {
      "min_ms": 80,
      "avg_ms": 150,
      "max_ms": 300,
      "notes": "Password hashing expensive"
    },
    "user_login": {
      "min_ms": 50,
      "avg_ms": 100,
      "max_ms": 200,
      "notes": "Password verification + JWT generation"
    },
    "add_review": {
      "min_ms": 30,
      "avg_ms": 60,
      "max_ms": 150,
      "notes": "Includes Feign call to User Service"
    },
    "create_product_admin": {
      "min_ms": 40,
      "avg_ms": 80,
      "max_ms": 150,
      "notes": "Database insert + cache update"
    }
  },
  "cache_statistics": {
    "cache_type": "Redis",
    "ttl_seconds": 60,
    "typical_hit_rate": "65-80%",
    "memory_per_product": "500 bytes",
    "max_products_in_cache": "10000"
  },
  "database_connections": {
    "postgresql_product_db": {
      "pool_size": 10,
      "max_pool_size": 20,
      "typical_queries_per_second": 100
    },
    "mongodb": {
      "pool_connections": 5,
      "typical_documents_in_reviews": "100000+",
      "typical_queries_per_second": 50
    }
  }
}
```

---

## Visual Flow Sequences

### Complete User Journey

```
┌─────────────────────────────────────────────────────────┐
│ USER JOURNEY: Registration → Login → Browse → Review    │
└─────────────────────────────────────────────────────────┘

1. REGISTRATION PHASE
   ┌─────────────────┐
   │ 1. User sends   │
   │ username, pwd,  │──HTTP POST──► ┌─────────────────────┐
   │ email           │               │ User Auth Service   │
   └─────────────────┘               │ Port 8081           │
                                     └────────┬────────────┘
                                              │
                                              ▼
                                      ┌──────────────────┐
                                      │  PostgreSQL DB   │
                                      │ INSERT user      │
                                      │ assigned role    │
                                      └──────────────────┘

2. LOGIN PHASE
   ┌─────────────────┐
   │ 2. User sends   │
   │ username, pwd   │──HTTP POST──► ┌─────────────────────┐
   └─────────────────┘               │ User Auth Service   │
                                     │ /api/auth/login     │
                                     └────────┬────────────┘
                                              │
                                      ┌──────▼──────────┐
                                      │ Verify password │
                                      │ Generate JWT ✓  │
                                      └────────┬────────┘
                                              │
   ◄─ JWT Token ─────────────────────────────┘
   (Client stores token)

3. BROWSING PRODUCTS
   ┌─────────────────┐
   │ 3. Get all      │
   │ products        │──HTTP GET───► ┌─────────────────────┐
   │ Token: JWT      │               │ Product Service     │
   └─────────────────┘               │ Port 8080           │
                                     │ /api/products       │
   ◄─ All Products ───────────────── └─────────────────────┘

4. VIEW SPECIFIC PRODUCT
   ┌─────────────────┐
   │ 4. Get product  │
   │ ID=1            │──HTTP GET───► ┌─────────────────────┐
   │ Token: JWT      │               │ Product Service     │
   └─────────────────┘               │ /api/products/1     │
                                     └────────┬────────────┘
                                              │
                                      ┌───────▼────────┐
                                      │ Check Redis ✓  │
                                      │ Cache hit!     │
                                      └────────┬───────┘
                                              │
   ◄─ Product (from Cache) ───────────────────┘
   (Fast response ~2ms)

5. VIEW REVIEWS FOR PRODUCT
   ┌─────────────────┐
   │ 5. Get reviews  │
   │ product=1       │──HTTP GET───► ┌──────────────────────┐
   │ Token: JWT      │               │ Product Service      │
   └─────────────────┘               │ /api/reviews/product/1
                                     └────────┬─────────────┘
                                              │
                                      ┌───────▼─────────┐
                                      │ MongoDB Query   │
                                      │ (reviews DB)    │
                                      └────────┬────────┘
                                              │
   ◄─ Reviews List ────────────────────────────┘

6. ADD REVIEW (USER ACTION)
   ┌──────────────────┐
   │ 6. Create review │
   │ rating: 5        │──HTTP POST──► ┌──────────────────────┐
   │ comment: "Great!"│               │ Product Service      │
   │ Token: JWT       │               │ /api/reviews         │
   └──────────────────┘               └────────┬─────────────┘
                                               │
                                   ┌───────────▼─────────┐
                                   │ Verify User        │
                                   │ (Feign → User Svc) │
                                   └───────────┬────────┘
                                               │
                                   ┌───────────▼──────────┐
                                   │ Save to MongoDB ✓   │
                                   └───────────┬─────────┘
                                               │
                                   ┌───────────▼──────────┐
                                   │ Publish to Kafka ✓  │
                                   │ (review-added-events)
                                   └──────────┬──────────┘
                                              │
   ◄─ Review Created (HTTP 200) ───────────────┘
   
   (Async Event Processing)
                                        ┌──────────────────┐
                                        │ Kafka Message    │
                                        │ in broker        │
                                        └─────────┬────────┘
                                                  │
                                        ┌─────────▼────────┐
                                        │ User Service     │
                                        │ Consumer listens │
                                        │ & processes      │
                                        └──────────────────┘
```

---

End of Data Flow Diagrams Document
