FROM 192.168.51.52:8082/casll/adoptopenjdk:8u392-b08-jdk-jammy

WORKDIR /opt

ADD *.jar casll-cooperation.jar

EXPOSE 8080

RUN ln -sf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime && echo "Asia/Shanghai" > /etc/timezone

ENTRYPOINT ["java","-jar","/opt/casll-cooperation.jar","--spring.profiles.active=prod"]

