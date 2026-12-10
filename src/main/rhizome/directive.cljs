(ns rhizome.directive)

(defmulti execute
  (fn [directive] (:do directive)))

(defmethod execute :default
  [directive]
  (println "rhizome.directive/execute not implemented for command: "
           (:do directive)))
