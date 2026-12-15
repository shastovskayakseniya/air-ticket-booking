pipeline {
    agent any

    parameters {
        choice(
            name: 'TARGET_ENV',
            choices: ['dev', 'test'],
            description: 'Environment for deployment and verification'
        )
    }

    environment {
        DEPLOY_DIR = 'C:\\JenkinsDeploy\\MyApplication'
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

        stage('Deploy') {
            steps {
                bat '''
                    @echo off
                    echo ===== Deploy =====

                    if not exist "target\\air-ticket-booking-1.0-SNAPSHOT.jar" (
                        echo ERROR: JAR not found in target/
                        exit /b 1
                    )
                    if not exist "config\\dev.properties" (
                        echo ERROR: config/dev.properties not found
                        exit /b 1
                    )
                    if not exist "config\\test.properties" (
                        echo ERROR: config/test.properties not found
                        exit /b 1
                    )

                    if not exist "%DEPLOY_DIR%" mkdir "%DEPLOY_DIR%"
                    if not exist "%DEPLOY_DIR%\\config" mkdir "%DEPLOY_DIR%\\config"
                    if not exist "%DEPLOY_DIR%\\backup" mkdir "%DEPLOY_DIR%\\backup"

                    if exist "%DEPLOY_DIR%\\application.jar" (
                        echo Backing up previous JAR...
                        copy /Y "%DEPLOY_DIR%\\application.jar" "%DEPLOY_DIR%\\backup\\previous-application.jar"
                        if errorlevel 1 exit /b 1
                    )

                    echo Copying new JAR...
                    copy /Y "target\\air-ticket-booking-1.0-SNAPSHOT.jar" "%DEPLOY_DIR%\\application.jar"
                    if errorlevel 1 exit /b 1

                    echo Copying configs...
                    copy /Y "config\\dev.properties" "%DEPLOY_DIR%\\config\\dev.properties"
                    if errorlevel 1 exit /b 1
                    copy /Y "config\\test.properties" "%DEPLOY_DIR%\\config\\test.properties"
                    if errorlevel 1 exit /b 1

                    echo Verifying deployed files...
                    if not exist "%DEPLOY_DIR%\\application.jar" exit /b 1
                    if not exist "%DEPLOY_DIR%\\config\\dev.properties" exit /b 1
                    if not exist "%DEPLOY_DIR%\\config\\test.properties" exit /b 1

                    echo Deploy OK
                '''
            }
        }

        stage('Run and Verify') {
            steps {
                bat '''
                    @echo off
                    echo ===== Run and Verify =====

                    set CONFIG=%DEPLOY_DIR%\\config\\%TARGET_ENV%.properties
                    if not exist "%CONFIG%" (
                        echo ERROR: Configuration not found: %CONFIG%
                        exit /b 1
                    )

                    java -Dapp.config=%CONFIG% -Dapp.demo.exit=true -jar "%DEPLOY_DIR%\\application.jar" > run-output.txt 2>&1
                    if errorlevel 1 (
                        echo ERROR: Application exited with non-zero code
                        type run-output.txt
                        exit /b 1
                    )

                    echo --- Application output ---
                    type run-output.txt
                    echo --- End of output ---

                    if "%TARGET_ENV%"=="dev" goto :checkDev
                    if "%TARGET_ENV%"=="test" goto :checkTest
                    echo ERROR: Unknown environment %TARGET_ENV%
                    exit /b 1

                    :checkDev
                    findstr /C:"Active bookings limit reached: 5 (environment: dev)" run-output.txt
                    if errorlevel 1 (
                        echo ERROR: Expected dev limit message not found
                        exit /b 1
                    )
                    goto :smokeOk

                    :checkTest
                    findstr /C:"Active bookings limit reached: 2 (environment: test)" run-output.txt
                    if errorlevel 1 (
                        echo ERROR: Expected test limit message not found
                        exit /b 1
                    )

                    :smokeOk
                    echo Smoke test passed for environment %TARGET_ENV%
                '''
            }
        }
    }
}
