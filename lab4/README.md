./run.sh http broker 8080
./run.sh http subscriber http://localhost:8080 grades
./run.sh http publisher http://localhost:8080 grades teacher teacher-secret-1

./run.sh grpc broker 50051
./run.sh grpc subscriber localhost:50051 grades
./run.sh grpc publisher localhost:50051 grades teacher teacher-secret-1
