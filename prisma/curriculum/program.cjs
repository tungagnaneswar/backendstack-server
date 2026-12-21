'use strict';
function program(code) {
  return 'import java.util.*;\n\npublic class Demo {\n    public static void main(String[] args) throws Exception {\n'+
    code.split('\n').map(line=>'        '+line).join('\n')+'\n    }\n}';
}
module.exports = { program };
