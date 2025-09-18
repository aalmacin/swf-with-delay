#!/bin/bash

# Deploy SWF Infrastructure using CloudFormation
# Usage: ./deploy.sh [environment] [aws-profile]

set -e

ENVIRONMENT=${1:-dev}
AWS_PROFILE=${2:-default}
STACK_NAME="swf-workflow-infrastructure-${ENVIRONMENT}"
TEMPLATE_FILE="swf-infrastructure.yaml"

echo "Deploying SWF infrastructure for environment: ${ENVIRONMENT}"
echo "Using AWS profile: ${AWS_PROFILE}"
echo "Stack name: ${STACK_NAME}"

# Validate template
echo "Validating CloudFormation template..."
aws cloudformation validate-template \
    --template-body file://${TEMPLATE_FILE} \
    --profile ${AWS_PROFILE}

# Deploy or update stack
echo "Deploying CloudFormation stack..."
aws cloudformation deploy \
    --template-file ${TEMPLATE_FILE} \
    --stack-name ${STACK_NAME} \
    --parameter-overrides Environment=${ENVIRONMENT} \
    --capabilities CAPABILITY_NAMED_IAM \
    --profile ${AWS_PROFILE} \
    --no-fail-on-empty-changeset

# Wait for stack to complete
echo "Waiting for stack deployment to complete..."
aws cloudformation wait stack-deploy-complete \
    --stack-name ${STACK_NAME} \
    --profile ${AWS_PROFILE}

# Output stack outputs
echo "Stack deployment completed successfully!"
echo "Stack outputs:"
aws cloudformation describe-stacks \
    --stack-name ${STACK_NAME} \
    --profile ${AWS_PROFILE} \
    --query 'Stacks[0].Outputs[*].[OutputKey,OutputValue]' \
    --output table

echo "Deployment complete!"
