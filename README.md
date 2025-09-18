# SWF Workflow Service

A Java Spring Boot application that uses AWS Simple Workflow (SWF) to orchestrate a workflow with three activities:

1. **API Request Activity**: Makes a request to an external service
2. **Status Check Activity**: Periodically checks the status of the external request (every 5 minutes)
3. **Email Notification Activity**: Sends an email notification when the external request is completed

## Architecture

```
┌─────────────────┐    ┌──────────────────┐    ┌─────────────────┐
│   REST API      │    │   SWF Workflow   │    │  AWS Services   │
│                 │    │                  │    │                 │
│ POST /workflow  │───▶│  ExternalService │───▶│  SWF Domain     │
│      /start     │    │  Workflow        │    │  SES            │
└─────────────────┘    └──────────────────┘    └─────────────────┘
                              │
                              ▼
                    ┌──────────────────┐
                    │   Activities     │
                    │                  │
                    │ • API Request    │
                    │ • Status Check   │
                    │ • Email Send     │
                    └──────────────────┘
```

## Features

- **AWS SWF Integration**: Full workflow orchestration using AWS Simple Workflow
- **CloudFormation**: Infrastructure as Code for AWS resources
- **Spring Boot**: Modern Java framework with auto-configuration
- **Docker Support**: Containerized deployment with Docker and docker-compose
- **Monitoring**: Health checks and actuator endpoints
- **Configuration**: Externalized configuration for different environments

## Prerequisites

- Java 17+
- Maven 3.6+
- AWS CLI configured with appropriate credentials
- Docker and Docker Compose (for containerized deployment)

## AWS Services Used

- **AWS SWF**: Workflow orchestration
- **AWS SES**: Email notifications
- **AWS IAM**: Access control and permissions

## Quick Start

### 1. Deploy Infrastructure

```bash
cd infrastructure
./deploy.sh dev your-aws-profile
```

### 2. Configure Application

Update `src/main/resources/application.yml` with your specific values:

```yaml
aws:
  swf:
    domain: your-swf-domain
external:
  api:
    base-url: https://your-external-api.com
aws:
  ses:
    from-email: your-email@domain.com
```

### 3. Run Locally

```bash
mvn spring-boot:run
```

### 4. Run with Docker

```bash
# Build and run
docker-compose up --build

# Run with local AWS services (LocalStack)
docker-compose --profile local-aws up
```

## API Usage

### Start a Workflow

```bash
curl -X POST http://localhost:8080/api/workflow/start \
  -H "Content-Type: application/json" \
  -d '{
    "requestId": "req-123",
    "externalApiUrl": "https://api.external-service.com/submit",
    "requestPayload": {
      "data": "your-data"
    },
    "notificationEmail": "user@example.com"
  }'
```

### Health Check

```bash
curl http://localhost:8080/api/workflow/health
```

## Configuration

### Environment Variables

| Variable | Description | Default |
|----------|-------------|---------|
| `AWS_REGION` | AWS region | `us-east-1` |
| `AWS_ACCESS_KEY_ID` | AWS access key | - |
| `AWS_SECRET_ACCESS_KEY` | AWS secret key | - |
| `SWF_DOMAIN` | SWF domain name | `swf-workflow-domain` |
| `EXTERNAL_API_URL` | External API base URL | `https://api.external-service.com` |
| `SES_FROM_EMAIL` | Email sender address | `noreply@example.com` |
| `STATUS_CHECK_INTERVAL` | Status check interval (minutes) | `5` |
| `STATUS_CHECK_MAX_RETRIES` | Max status check retries | `24` |

### Profiles

- `default`: Standard configuration
- `docker`: Configuration optimized for containerized deployment
- `local`: Configuration for local development

## Workflow Details

### Workflow Execution Flow

1. **Start**: Workflow receives a `WorkflowRequest` with external API details
2. **API Request**: Makes initial request to external service
3. **Status Polling**: Checks status every 5 minutes until completion
4. **Email Notification**: Sends completion notification via AWS SES

### Activity Timeouts

- **Schedule to Start**: 60 seconds
- **Start to Close**: 300 seconds (5 minutes)
- **Heartbeat**: 60 seconds
- **Schedule to Close**: 600 seconds (10 minutes)

### Retry Logic

- Status check retries: 24 times (2 hours with 5-minute intervals)
- Activity failures are logged and workflow may fail or retry based on configuration

## Development

### Project Structure

```
src/
├── main/
│   ├── java/com/example/swfworkflow/
│   │   ├── activity/          # SWF Activities
│   │   ├── config/            # Configuration classes
│   │   ├── controller/        # REST Controllers
│   │   ├── model/             # Data models
│   │   ├── service/           # Business logic
│   │   └── workflow/          # SWF Workflow definitions
│   └── resources/
│       └── application.yml    # Application configuration
├── test/                      # Unit and integration tests
└── infrastructure/            # CloudFormation templates
```

### Building

```bash
# Compile and run tests
mvn clean test

# Package application
mvn clean package

# Skip tests
mvn clean package -DskipTests
```

### Testing

The application includes comprehensive tests for:

- Unit tests for individual activities
- Integration tests for workflow execution
- Controller tests for REST endpoints

```bash
mvn test
```

## Monitoring and Logging

### Health Endpoints

- `/actuator/health` - Application health status
- `/actuator/info` - Application information
- `/actuator/metrics` - Application metrics

### Logging

The application uses SLF4J with Logback. Log levels can be configured per package:

```yaml
logging:
  level:
    com.example.swfworkflow: DEBUG
    software.amazon.awssdk: INFO
```

## Deployment

### AWS Deployment

1. Deploy CloudFormation stack for SWF and IAM resources
2. Build and push Docker image to ECR
3. Deploy to ECS, EKS, or EC2 with appropriate IAM roles

### Local Development

Use LocalStack to simulate AWS services locally:

```bash
docker-compose --profile local-aws up
```

## Troubleshooting

### Common Issues

1. **SWF Domain Not Found**: Ensure CloudFormation stack is deployed
2. **SES Email Failures**: Verify email addresses are verified in SES
3. **Activity Timeouts**: Check external API response times and adjust timeouts
4. **Permission Errors**: Verify IAM roles have necessary SWF and SES permissions

### Logs

Check application logs for detailed error information:

```bash
# Docker logs
docker-compose logs -f swf-workflow-service

# Local application logs
tail -f logs/application.log
```

## Contributing

1. Fork the repository
2. Create a feature branch
3. Make your changes
4. Add tests for new functionality
5. Submit a pull request

## License

This project is licensed under the MIT License - see the LICENSE file for details.
