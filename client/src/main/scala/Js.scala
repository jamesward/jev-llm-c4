import scala.scalajs.js
import scala.scalajs.js.annotation.JSName

/**
 * JavaScript's own array methods, typed. The script uses these rather than Scala's collections, whose classes would be
 * most of the linked script.
 */
object Js:

  @js.native
  trait ArrayMethods[A] extends js.Object:
    def map[B](f: js.Function1[A, B]): js.Array[B] = js.native
    def filter(f: js.Function1[A, Boolean]): js.Array[A] = js.native
    def forEach(f: js.Function1[A, Unit]): Unit = js.native
    @JSName("forEach") def forEachIndexed(f: js.Function2[A, Int, Unit]): Unit = js.native
    def every(f: js.Function1[A, Boolean]): Boolean = js.native
    def find(f: js.Function1[A, Boolean]): js.UndefOr[A] = js.native
    def reduce[B](f: js.Function2[B, A, B], initial: B): B = js.native
    def slice(): js.Array[A] = js.native
    def reverse(): js.Array[A] = js.native

  // a JavaScript array is its own methods' receiver: the view costs nothing at runtime
  extension [A](as: js.Array[A]) inline def native: ArrayMethods[A] = as.asInstanceOf[ArrayMethods[A]]
