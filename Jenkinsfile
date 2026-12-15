pipeline {
    agent any

    parameters {
        choice(
            name: 'TARGET_ENV',
            choices: ['dev', 'test'],
            description: 'Environment for config validation'
        )
    }

    stages {
        stage('Java Version') {
            steps {
                bat '"C:\\Program Files\\apache-maven-3.9.16\\bin\\mvn.cmd" -version'
            }
        }

        stage('Build') {
            steps {
                bat '"C:\\Program Files\\apache-maven-3.9.16\\bin\\mvn.cmd" compile'
            }
        }

        stage('Static Analysis') {
            steps {
                bat '"C:\\Program Files\\apache-maven-3.9.16\\bin\\mvn.cmd" checkstyle:check'
            }
        }

        stage('Test') {
            steps {
                bat '"C:\\Program Files\\apache-maven-3.9.16\\bin\\mvn.cmd" test'
            }
        }

        stage('Package') {
            steps {
                bat '"C:\\Program Files\\apache-maven-3.9.16\\bin\\mvn.cmd" package -DskipTests'
            }
        }

        stage('Validate Config') {
            steps {
                script {
                    def configPath = "config/${params.TARGET_ENV}.properties"
                    if (!fileExists(configPath)) {
                        error("Config not found: ${configPath}")
                    }
                    bat "java -Dapp.config=${configPath} -Dapp.demo.exit=true -jar target\\air-ticket-booking-1.0-SNAPSHOT.jar"
                }
            }
        }

        stage('Run with Secret') {
            steps {
                withCredentials([string(credentialsId: 'test-secret-token', variable: 'TEST_SECRET')]) {
                    bat """
                        @echo off
                        java -Dapp.config=config/${params.TARGET_ENV}.properties -Dapp.demo.exit=true -jar target\\air-ticket-booking-1.0-SNAPSHOT.jar
                    """
                }
            }
        }
    }
}