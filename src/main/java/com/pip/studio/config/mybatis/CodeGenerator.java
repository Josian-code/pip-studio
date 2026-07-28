package com.pip.studio.config.mybatis;


import com.baomidou.mybatisplus.core.exceptions.MybatisPlusException;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.generator.FastAutoGenerator;
import com.baomidou.mybatisplus.generator.config.OutputFile;
import com.baomidou.mybatisplus.generator.engine.FreemarkerTemplateEngine;
import com.pip.studio.common.entity.BaseEntity;
import org.apache.commons.lang3.StringUtils;

import java.util.Collections;
import java.util.Scanner;

/**
 * MyBatis-plus CodeGenerator
 */
public class CodeGenerator {

    /**
     * <p>
     * 读取控制台内容
     * </p>
     */
    public static String scanner(String tip) {
        Scanner scanner = new Scanner(System.in);
        StringBuilder help = new StringBuilder();
        help.append("请输入" + tip + "：");
        System.out.println(help.toString());
        if (scanner.hasNext()) {
            String ipt = scanner.next();
            if (StringUtils.isNotEmpty(ipt)) {
                return ipt;
            }
        }
        throw new MybatisPlusException("请输入正确的" + tip + "！");
    }

    /**
     * 执行 MyBatis-Plus 代码生成，生成结果必须使用 PostgreSQL 和小写 f_ 字段规范。
     *
     * @param args 命令行参数，当前未使用
     */
    public static void main(String[] args) {
        //1、配置数据源
        FastAutoGenerator.create("jdbc:postgresql://127.0.0.1:15432/pip_studio",
                        "pip_studio", "pip_studio_dev")

                //2、全局配置
                .globalConfig(builder -> {
                    builder.author("apollo") // 设置作者
                            .enableSwagger() // 开启 swagger 模式
                            //.fileOverride() // 覆盖已生成文件
                            .disableOpenDir()
                            .outputDir(System.getProperty("user.dir") + "/src/main/java"); // 指定输出目录
//                            .commentDate("yyyy-MM-dd"); //注释日期
                })
                //3、包配置
                .packageConfig(builder -> {
                    builder.parent("com.pip.studio") // 设置父包名
                            //.moduleName("common") // 设置父包模块名
//                            .entity("entity")
//                            .service("service")
//                            .serviceImpl("serviceImpl")
//                            .controller("controller")
//                            .mapper("mapper")
//                            .xml("mapper")
                            .pathInfo(Collections.singletonMap(OutputFile.xml, System.getProperty("user.dir") + "/src/main/resources/mapper")); // 设置mapperXml生成路径
                })
                //4、策略配置
                .strategyConfig(builder -> {
                    builder.addInclude(scanner("表名，多个英文逗号分割").split(",")) // 设置需要生成的表名
                            //.addTablePrefix("tb_") // 设置过滤表前缀
                            .addFieldPrefix("f_")//增加过滤字段前缀
                            .serviceBuilder()   // service 配置策略
                            .formatServiceFileName("I%sService")
                            .formatServiceImplFileName("%sServiceImpl")

                            .entityBuilder()
                            .superClass(BaseEntity.class) //设置父类
                            .addSuperEntityColumns("f_id", "f_refresh_time", "f_deleted", "f_create_time", "f_update_time", "f_version") // 添加父类公共字段
                            .enableLombok() // 开启Lombok
                            .enableTableFieldAnnotation()   // 开启生成实体时生成字段注解
                            .versionColumnName("f_version") //乐观锁字段名
                            .logicDeleteColumnName("f_deleted")  //逻辑删除字段名

                            .controllerBuilder()    // controller 策略配置
                            .formatFileName("%sController")
                            .enableRestStyle()  // 开启 RestController

                            .mapperBuilder()    //mapper 策略配置
                            .superClass(BaseMapper.class)   // 继承哪个父类
                            .formatMapperFileName("%sMapper")
                            .enableMapperAnnotation()   // @mapper 开启
                            .formatXmlFileName("%sMapper"); // xml 名

                })
                //5、模板引擎配置
                .templateEngine(new FreemarkerTemplateEngine())
                //6、执行
                .execute();

    }

}
